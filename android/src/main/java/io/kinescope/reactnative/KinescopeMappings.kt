package io.kinescope.reactnative

import androidx.media3.exoplayer.offline.Download
import io.kinescope.sdk.utils.LiveInformerFormatter
import java.net.URLEncoder

/** Pure mappings between the JS API and the SDK, kept apart from the views for unit tests. */
internal object KinescopeMappings {

  /** A live broadcast whose scheduled start (`live.starts_at`) is still ahead. */
  fun isLiveNotStarted(startsAt: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
    val start = startsAt?.takeIf { it.isNotBlank() }
      ?.let { LiveInformerFormatter.parseLiveStartDateMillis(it) }
      ?: return false
    return start > nowMs
  }

  /** `quality` prop → `KinescopePlayerOptions.quality`: `auto`, `audio` or a height such as `720`. */
  fun qualityOption(quality: String): String {
    val normalized = quality.trim().lowercase()
    return when {
      normalized.isEmpty() || normalized == "auto" -> "auto"
      normalized.startsWith("audio") -> "audio"
      // The height is the first number: `720p`, `1080p60`.
      else -> Regex("""\d+""").find(normalized)?.value ?: "auto"
    }
  }

  /**
   * Name of the rendition with this picture size. `quality_map` names a rendition by its height,
   * which is the long side for portrait videos.
   */
  fun qualityName(width: Int, height: Int, qualityMap: List<Pair<String, Int>>): String =
    qualityMap.firstOrNull { (_, mapHeight) -> mapHeight == height || mapHeight == width }?.first
      ?: "${height}p"

  /** media3 download state → `KinescopeDownload.state`. */
  fun downloadState(state: Int): String = when (state) {
    Download.STATE_QUEUED, Download.STATE_RESTARTING -> "queued"
    Download.STATE_DOWNLOADING -> "downloading"
    Download.STATE_STOPPED -> "paused"
    Download.STATE_COMPLETED -> "completed"
    Download.STATE_FAILED -> "failed"
    Download.STATE_REMOVING -> "removed"
    else -> "queued"
  }

  /** 0…1 from the media3 percentage; a completed download is 1. */
  fun downloadProgress(state: Int, percent: Int): Double =
    if (state == Download.STATE_COMPLETED) 1.0 else percent.coerceIn(0, 100) / 100.0

  /**
   * A Kinescope license URL that ends with `token=` takes the token of the viewer for a download.
   * Without one the URL stays as the metadata gives it, as the iOS SDK sends it.
   */
  fun offlineLicenseUrl(licenseUrl: String?, drmAuthToken: String, forDownload: Boolean): String? {
    val url = licenseUrl?.trim()?.ifEmpty { null } ?: return null
    return if (url.endsWith("token=") && forDownload && drmAuthToken.isNotEmpty()) {
      url + URLEncoder.encode(drmAuthToken, "UTF-8")
    } else {
      url
    }
  }

  /** `#RRGGBB` for `KinescopePlayerOptions.accentColor`; `null` keeps the SDK colour. */
  fun accentColor(color: Int?, default: String): String =
    color?.let { String.format("#%06X", 0xFFFFFF and it) } ?: default

  /**
   * `User-Agent` of every Kinescope request:
   * `KinescopeReactNative/2.0.0 (Android 16; kotlin-kinescope-player 0.1.23)`.
   */
  fun userAgent(packageVersion: String, osVersion: String?, sdkVersion: String): String =
    "KinescopeReactNative/$packageVersion (Android ${osVersion ?: "unknown"}; kotlin-kinescope-player $sdkVersion)"

  /** `https://` and a trailing `/` for a host such as `video.example.com`. */
  fun normalizeEndpoint(value: String): String {
    val withScheme = if (value.contains("://")) value else "https://$value"
    return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
  }
}
