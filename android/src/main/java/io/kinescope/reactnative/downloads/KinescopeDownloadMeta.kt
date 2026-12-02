package io.kinescope.reactnative.downloads

import android.os.Handler
import android.os.Looper
import io.kinescope.reactnative.KinescopeGlobalConfig
import io.kinescope.sdk.download.OfflineDownloadQualityHelper
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject

/** What a download needs from `{videoId}.json`. Also stored in the download request to play it offline. */
internal data class KinescopeDownloadMeta(
  val videoId: String,
  val title: String,
  val duration: Double,
  val posterUrl: String,
  val hlsLink: String,
  val licenseUrl: String?,
  val qualities: List<OfflineDownloadQualityHelper.QualityMapHint>,
  val height: Int = 0,
  val qualityName: String? = null,
) {
  fun toJson(): String = JSONObject()
    .put("videoId", videoId)
    .put("title", title)
    .put("duration", duration)
    .put("posterUrl", posterUrl)
    .put("hlsLink", hlsLink)
    .put("licenseUrl", licenseUrl ?: "")
    .put("height", height)
    .put("qualityName", qualityName ?: "")
    .toString()

  companion object {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build()

    /**
     * Reads `{videoId}.json`; [callback] runs on the main thread.
     * @param forDownload the license URL takes the token of the viewer, see [offlineLicenseUrl].
     */
    fun fetch(
      videoId: String,
      drmAuthToken: String,
      forDownload: Boolean = true,
      callback: (Result<KinescopeDownloadMeta>) -> Unit,
    ) {
      val encodedId = URLEncoder.encode(videoId, "UTF-8")
      val query = if (drmAuthToken.isNotEmpty()) "?drmauthtoken=${URLEncoder.encode(drmAuthToken, "UTF-8")}" else ""
      val request = Request.Builder()
        .url("${KinescopeGlobalConfig.effectiveEndpoint}$encodedId.json$query")
        .header("Referer", KinescopeGlobalConfig.effectiveReferer(null))
        .header("User-Agent", KinescopeGlobalConfig.userAgent)
        .build()
      http.newCall(request).enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
          mainHandler.post { callback(Result.failure(KinescopeDownloadException("NETWORK", e.message ?: "Network error"))) }
        }

        override fun onResponse(call: Call, response: Response) {
          val result = response.use {
            if (!it.isSuccessful) {
              Result.failure(KinescopeDownloadException("LOAD_FAILED", "Video metadata request failed with status ${it.code}"))
            } else {
              try {
                Result.success(parse(videoId, it.body?.string().orEmpty(), drmAuthToken, forDownload))
              } catch (e: KinescopeDownloadException) {
                Result.failure(e)
              } catch (e: Exception) {
                Result.failure(KinescopeDownloadException("LOAD_FAILED", e.message ?: "Invalid video metadata"))
              }
            }
          }
          mainHandler.post { callback(result) }
        }
      })
    }

    private fun parse(
      videoId: String,
      body: String,
      drmAuthToken: String,
      forDownload: Boolean,
    ): KinescopeDownloadMeta {
      val json = JSONObject(body)
      val hlsLink = json.optString("hls_link")
      if (hlsLink.isEmpty()) {
        throw KinescopeDownloadException("NO_STREAM", "The video has no HLS stream to download")
      }
      val qualityMap = json.optJSONArray("quality_map")
      val qualities = (0 until (qualityMap?.length() ?: 0)).mapNotNull { index ->
        val item = qualityMap?.optJSONObject(index) ?: return@mapNotNull null
        OfflineDownloadQualityHelper.QualityMapHint(
          height = item.optInt("height"),
          name = item.optString("name"),
          label = item.optString("label").ifEmpty { null },
        )
      }
      val rawLicense = json.optJSONObject("drm")?.optJSONObject("widevine")?.optString("licenseUrl")?.trim()
      val licenseUrl = offlineLicenseUrl(rawLicense, drmAuthToken, forDownload)
      return KinescopeDownloadMeta(
        videoId = videoId,
        title = json.optString("title"),
        duration = json.optDouble("duration", 0.0),
        posterUrl = json.optJSONObject("poster")?.optString("url").orEmpty(),
        hlsLink = hlsLink,
        licenseUrl = licenseUrl,
        qualities = qualities,
      )
    }

    fun fromRequestData(data: ByteArray?): KinescopeDownloadMeta? {
      if (data == null || data.isEmpty()) return null
      return try {
        val json = JSONObject(String(data, StandardCharsets.UTF_8))
        KinescopeDownloadMeta(
          videoId = json.optString("videoId"),
          title = json.optString("title"),
          duration = json.optDouble("duration", 0.0),
          posterUrl = json.optString("posterUrl"),
          hlsLink = json.optString("hlsLink"),
          licenseUrl = json.optString("licenseUrl").ifEmpty { null },
          qualities = emptyList(),
          height = json.optInt("height", 0),
          qualityName = json.optString("qualityName").ifEmpty { null },
        )
      } catch (_: Exception) {
        null
      }
    }
  }
}

internal class KinescopeDownloadException(val code: String, message: String) : Exception(message)

/**
 * A Kinescope license URL that ends with `token=` takes the token of the viewer for a download.
 * Without one the URL stays as the metadata gives it, as the iOS SDK sends it.
 */
internal fun offlineLicenseUrl(licenseUrl: String?, drmAuthToken: String, forDownload: Boolean): String? {
  val url = licenseUrl?.trim()?.ifEmpty { null } ?: return null
  return if (url.endsWith("token=") && forDownload && drmAuthToken.isNotEmpty()) {
    url + URLEncoder.encode(drmAuthToken, "UTF-8")
  } else {
    url
  }
}
