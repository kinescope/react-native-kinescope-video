package io.kinescope.reactnative

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableMap
import io.kinescope.sdk.download.DownloadVideoOffline
import io.kinescope.sdk.download.DrmConfigurator
import io.kinescope.sdk.download.DrmContentProtection
import io.kinescope.sdk.download.OfflineDownloadQualityHelper
import io.kinescope.sdk.download.VideoDownloadManager
import io.kinescope.sdk.download.VideoDownloadService
import io.kinescope.sdk.player.KinescopeSecureDecoderWorkaround
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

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
 * Offline downloads through the media3 download manager of the SDK (`DownloadVideoOffline`).
 *
 * The SDK gives the download primitives; the steps its demo app performs around them live here:
 * reading `{videoId}.json`, getting the offline Widevine license from a probe player,
 * pause and resume through `DownloadService`, and the progress, which media3 does not push.
 */
@OptIn(markerClass = [UnstableApi::class])
internal object KinescopeDownloads {

  private const val STOP_REASON_PAUSED = 1
  private const val PROGRESS_INTERVAL_MS = 500L
  private const val LICENSE_TIMEOUT_MS = 20_000L

  private val mainHandler = Handler(Looper.getMainLooper())
  private val http = OkHttpClient.Builder()
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .build()

  @Volatile private var context: Context? = null
  private var probePlayer: ExoPlayer? = null

  private val listener = object : DownloadManager.Listener {
    override fun onDownloadChanged(
      downloadManager: DownloadManager,
      download: Download,
      finalException: Exception?,
    ) {
      emit(download)
      scheduleProgress()
    }

    override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
      emit(toMap(download, stateOverride = "removed"))
    }
  }

  private val progressRunnable = object : Runnable {
    override fun run() {
      val context = context ?: return
      val active = VideoDownloadManager.getActiveDownloads(context)
      active.forEach(::emit)
      if (active.isNotEmpty()) {
        mainHandler.postDelayed(this, PROGRESS_INTERVAL_MS)
      }
    }
  }

  fun init(context: Context) {
    if (this.context != null) return
    val appContext = context.applicationContext
    this.context = appContext
    DownloadVideoOffline.initialize(appContext)
    VideoDownloadManager.addDownloadListener(appContext, listener)
    scheduleProgress()
  }

  private fun requireContext(): Context =
    context ?: throw KinescopeDownloadException("NOT_INITIALIZED", "Downloads are not initialized")

  // region Commands

  fun qualities(videoId: String, drmAuthToken: String, callback: (Result<List<Pair<String, Int>>>) -> Unit) {
    fetchMeta(videoId, drmAuthToken, forDownload = false) { result ->
      result.fold(
        onSuccess = { meta -> listQualities(meta, callback) },
        onFailure = { callback(Result.failure(it)) },
      )
    }
  }

  fun start(videoId: String, height: Int, drmAuthToken: String, callback: (Result<Unit>) -> Unit) {
    val context = try {
      requireContext()
    } catch (e: Exception) {
      callback(Result.failure(e))
      return
    }
    val existing = VideoDownloadManager.getDownloadById(videoId)
    if (existing != null && existing.state == Download.STATE_COMPLETED) {
      callback(Result.success(Unit))
      return
    }
    fetchMeta(videoId, drmAuthToken) { metaResult ->
      val meta = metaResult.getOrElse {
        callback(Result.failure(it))
        return@fetchMeta
      }
      pickQuality(meta, height) { qualityResult ->
        val (name, pickedHeight) = qualityResult.getOrElse {
          callback(Result.failure(it))
          return@pickQuality
        }
        val withQuality = meta.copy(height = pickedHeight, qualityName = name)
        val licenseUrl = withQuality.licenseUrl
        if (licenseUrl == null) {
          enqueue(context, withQuality, keySetId = null, callback)
        } else {
          acquireOfflineLicense(context, withQuality, licenseUrl) { keyResult ->
            keyResult.fold(
              onSuccess = { keySetId -> enqueue(context, withQuality, keySetId, callback) },
              onFailure = { callback(Result.failure(it)) },
            )
          }
        }
      }
    }
  }

  fun pause(videoId: String) {
    val context = context ?: return
    DownloadService.sendSetStopReason(context, VideoDownloadService::class.java, videoId, STOP_REASON_PAUSED, false)
  }

  fun resume(videoId: String) {
    val context = context ?: return
    DownloadService.sendSetStopReason(
      context, VideoDownloadService::class.java, videoId, Download.STOP_REASON_NONE, false,
    )
    scheduleProgress()
  }

  fun remove(videoId: String): Boolean {
    val context = context ?: return false
    val existing = VideoDownloadManager.getDownloadById(videoId) ?: return false
    DownloadVideoOffline.removeDownload(context, existing.request.id)
    return true
  }

  fun removeAll() {
    val context = context ?: return
    DownloadService.sendRemoveAllDownloads(context, VideoDownloadService::class.java, false)
  }

  fun list(): List<WritableMap> {
    val context = context ?: return emptyList()
    return VideoDownloadManager.getAllDownloadsWithActiveFirst(context).map { toMap(it) }
  }

  /** The completed download of a video, for offline playback. */
  fun completedDownload(videoId: String): Download? {
    context ?: return null
    return VideoDownloadManager.getDownloadById(videoId)?.takeIf { it.state == Download.STATE_COMPLETED }
  }

  fun offlineKeySetId(download: Download): ByteArray? {
    val context = context ?: return download.request.keySetId
    return download.request.keySetId ?: DrmConfigurator(context).loadOfflineLicenseFromStorage(download.request.id)
  }

  // endregion

  // region Metadata

  private fun fetchMeta(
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
              Result.success(parseMeta(videoId, it.body?.string().orEmpty(), drmAuthToken, forDownload))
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

  private fun parseMeta(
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
    val licenseUrl = KinescopeMappings.offlineLicenseUrl(rawLicense, drmAuthToken, forDownload)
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

  private fun listQualities(meta: KinescopeDownloadMeta, callback: (Result<List<Pair<String, Int>>>) -> Unit) {
    val fromMap = OfflineDownloadQualityHelper.qualitiesFromQualityMap(meta.qualities)
    if (fromMap.isNotEmpty()) {
      callback(Result.success(fromMap.map { it.label to it.height }.sortedByDescending { it.second }))
      return
    }
    val context = context ?: return callback(Result.failure(KinescopeDownloadException("NOT_INITIALIZED", "Downloads are not initialized")))
    DownloadVideoOffline.listDownloadQualities(
      context = context,
      manifestUri = Uri.parse(meta.hlsLink),
      qualityMap = meta.qualities,
      drmLicenseUrl = meta.licenseUrl,
    ) { result ->
      callback(result.map { list -> list.map { it.label to it.height }.sortedByDescending { it.second } })
    }
  }

  private fun pickQuality(meta: KinescopeDownloadMeta, height: Int, callback: (Result<Pair<String, Int>>) -> Unit) {
    listQualities(meta) { result ->
      result.fold(
        onSuccess = { qualities ->
          val picked = qualities.firstOrNull { it.second == height }
            ?: qualities.firstOrNull { height > 0 && it.second <= height }
            ?: qualities.firstOrNull()
          if (picked == null) {
            callback(Result.failure(KinescopeDownloadException("NO_QUALITY", "The video has no downloadable quality")))
          } else {
            callback(Result.success(picked))
          }
        },
        onFailure = { callback(Result.failure(it)) },
      )
    }
  }

  // endregion

  // region Download

  private fun enqueue(context: Context, meta: KinescopeDownloadMeta, keySetId: ByteArray?, callback: (Result<Unit>) -> Unit) {
    DownloadVideoOffline.startDownloadWithQuality(
      context = context,
      contentId = meta.videoId,
      manifestUri = Uri.parse(meta.hlsLink),
      videoHeightPx = meta.height,
      mimeType = MimeTypes.APPLICATION_M3U8,
      data = meta.toJson().toByteArray(StandardCharsets.UTF_8),
      keySetId = keySetId,
      drmLicenseUrl = meta.licenseUrl,
      qualityHint = meta.qualityName,
      onError = { error ->
        mainHandler.post {
          callback(Result.failure(KinescopeDownloadException("DOWNLOAD_FAILED", error.message ?: "Download failed to start")))
        }
      },
      onStarted = {
        mainHandler.post {
          scheduleProgress()
          callback(Result.success(Unit))
        }
      },
    )
  }

  /**
   * Widevine offline license, the way the SDK demo gets it: a muted probe player opens the
   * protected stream, its tracks give the PSSH, and `DrmConfigurator` downloads the license.
   */
  private fun acquireOfflineLicense(
    context: Context,
    meta: KinescopeDownloadMeta,
    licenseUrl: String,
    callback: (Result<ByteArray>) -> Unit,
  ) {
    if (probePlayer != null) {
      callback(Result.failure(KinescopeDownloadException("BUSY", "Another protected download is starting")))
      return
    }
    var finished = false
    var licenseRequested = false
    fun finish(result: Result<ByteArray>) {
      if (finished) return
      finished = true
      mainHandler.removeCallbacksAndMessages(LICENSE_TOKEN)
      releaseProbe()
      callback(result)
    }

    // The same Referer and User-Agent as the metadata request: domain-restricted videos need them.
    val requestHeaders = mapOf("Referer" to KinescopeGlobalConfig.effectiveReferer(null))
    val dataSourceFactory = DefaultHttpDataSource.Factory()
      .setUserAgent(KinescopeGlobalConfig.userAgent)
      .setDefaultRequestProperties(requestHeaders)
    val player = ExoPlayer.Builder(context)
      .setRenderersFactory(KinescopeSecureDecoderWorkaround.applyTo(DefaultRenderersFactory(context)))
      .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
      .build()
    probePlayer = player
    player.volume = 0f

    fun requestLicense(pssh: ByteArray) {
      if (finished || licenseRequested) return
      licenseRequested = true
      android.util.Log.d("KinescopeRN", "offline license: PSSH found, ${pssh.size} bytes")
      releaseProbe()
      DrmConfigurator(context).downloadOfflineLicense(
        videoUrl = meta.hlsLink,
        drmContentProtection = DrmContentProtection(
          schemeUri = C.WIDEVINE_UUID.toString(),
          licenseUrl = licenseUrl,
          schemeUuid = C.WIDEVINE_UUID,
        ),
        contentId = meta.videoId,
        psshData = pssh,
      ) { keySetId ->
        mainHandler.post {
          if (keySetId != null) {
            finish(Result.success(keySetId))
          } else {
            finish(Result.failure(KinescopeDownloadException("DRM_LICENSE_FAILED", "Could not get the offline DRM license")))
          }
        }
      }
    }

    // HLS keeps the key in the media playlists: the track list often has no DRM data,
    // the input format of the decoder has it (the SDK demo reads `videoFormat` for that).
    player.addAnalyticsListener(object : AnalyticsListener {
      override fun onVideoInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
      ) {
        extractPssh(format.drmInitData)?.let(::requestLicense)
      }

      override fun onAudioInputFormatChanged(
        eventTime: AnalyticsListener.EventTime,
        format: Format,
        decoderReuseEvaluation: DecoderReuseEvaluation?,
      ) {
        extractPssh(format.drmInitData)?.let(::requestLicense)
      }
    })
    player.addListener(object : Player.Listener {
      override fun onTracksChanged(tracks: Tracks) {
        extractPssh(tracks)?.let(::requestLicense)
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_READY) {
          (extractPssh(player.currentTracks)
            ?: extractPssh(player.videoFormat?.drmInitData)
            ?: extractPssh(player.audioFormat?.drmInitData))?.let(::requestLicense)
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        mainHandler.postAtTime({
          finish(Result.failure(KinescopeDownloadException("DRM_LICENSE_FAILED", error.message ?: "DRM error")))
        }, LICENSE_TOKEN, android.os.SystemClock.uptimeMillis() + 1000)
      }
    })
    mainHandler.postAtTime({
      finish(Result.failure(KinescopeDownloadException("DRM_LICENSE_TIMEOUT", "Timed out waiting for the DRM license")))
    }, LICENSE_TOKEN, android.os.SystemClock.uptimeMillis() + LICENSE_TIMEOUT_MS)

    player.setMediaItem(
      MediaItem.Builder()
        .setUri(meta.hlsLink)
        .setDrmConfiguration(
          MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
            .setLicenseUri(licenseUrl)
            .setLicenseRequestHeaders(requestHeaders)
            .setMultiSession(true)
            .build(),
        )
        .build(),
    )
    player.prepare()
  }

  private val LICENSE_TOKEN = Any()

  private fun extractPssh(tracks: Tracks): ByteArray? {
    for (group in tracks.groups) {
      for (index in 0 until group.length) {
        extractPssh(group.getTrackFormat(index).drmInitData)?.let { return it }
      }
    }
    return null
  }

  private fun extractPssh(drmInitData: DrmInitData?): ByteArray? {
    drmInitData ?: return null
    for (scheme in 0 until drmInitData.schemeDataCount) {
      val data = drmInitData.get(scheme)
      if (data.matches(C.WIDEVINE_UUID) && data.hasData()) {
        return data.data
      }
    }
    return null
  }

  private fun releaseProbe() {
    val player = probePlayer ?: return
    probePlayer = null
    try {
      player.stop()
      player.release()
    } catch (_: Exception) {
    }
  }

  // endregion

  // region Events

  private fun scheduleProgress() {
    mainHandler.removeCallbacks(progressRunnable)
    mainHandler.post(progressRunnable)
  }

  private fun emit(download: Download) = emit(toMap(download))

  private fun emit(map: WritableMap) {
    KinescopeModuleEvents.onDownloadChange?.invoke(map)
  }

  private fun toMap(download: Download, stateOverride: String? = null): WritableMap {
    val meta = KinescopeDownloadMeta.fromRequestData(download.request.data)
    val (percent, bytes) = VideoDownloadManager.getDownloadProgress(download)
    val state = stateOverride ?: KinescopeMappings.downloadState(download.state)
    val progress = KinescopeMappings.downloadProgress(download.state, percent)
    return Arguments.createMap().apply {
      putString("videoId", meta?.videoId?.ifEmpty { null } ?: download.request.id)
      putString("state", state)
      putDouble("progress", progress)
      putDouble("bytesDownloaded", bytes.toDouble())
      putString("title", meta?.title.orEmpty())
      putDouble("duration", meta?.duration ?: 0.0)
      putString("posterUrl", meta?.posterUrl.orEmpty())
      putDouble("height", (meta?.height ?: 0).toDouble())
      putString(
        "error",
        if (download.state == Download.STATE_FAILED) "Download failed (reason ${download.failureReason})" else "",
      )
    }
  }

  // endregion
}
