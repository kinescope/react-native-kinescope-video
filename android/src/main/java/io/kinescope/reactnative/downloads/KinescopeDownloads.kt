package io.kinescope.reactnative.downloads

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.source.MediaSource
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableMap
import io.kinescope.reactnative.KinescopeModuleEvents
import io.kinescope.sdk.download.DownloadVideoOffline
import io.kinescope.sdk.download.DrmConfigurator
import io.kinescope.sdk.download.OfflineDownloadQualityHelper
import io.kinescope.sdk.download.VideoDownloadManager
import io.kinescope.sdk.download.VideoDownloadService
import java.nio.charset.StandardCharsets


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
  private const val DEFAULT_LICENSE_URL = "https://license.kinescope.io/"

  private val mainHandler = Handler(Looper.getMainLooper())

  @Volatile private var context: Context? = null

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
    KinescopeDownloadMeta.fetch(videoId, drmAuthToken, forDownload = false) { result ->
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
    KinescopeDownloadMeta.fetch(videoId, drmAuthToken) { metaResult ->
      val meta = metaResult.getOrElse {
        callback(Result.failure(it))
        return@fetch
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
          KinescopeOfflineLicense.acquire(context, withQuality, licenseUrl) { keyResult ->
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

  /** What a player needs to play a downloaded video. */
  class OfflinePlayback(
    val mediaSource: MediaSource,
    /** Height of the downloaded rendition, 0 when the metadata has none. */
    val height: Int,
    val qualityName: String,
    val title: String,
    val posterUrl: String,
  )

  /**
   * The source of a completed download, read from the download cache with its offline Widevine
   * license, the way the SDK demo plays it: the SDK has no offline source of its own.
   * `null` when the video is not downloaded.
   */
  fun offlinePlayback(context: Context, videoId: String): OfflinePlayback? {
    init(context)
    val download = VideoDownloadManager.getDownloadById(videoId)
      ?.takeIf { it.state == Download.STATE_COMPLETED }
      ?: return null
    val meta = KinescopeDownloadMeta.fromRequestData(download.request.data)
    val keySetId = download.request.keySetId
      ?: DrmConfigurator(context).loadOfflineLicenseFromStorage(download.request.id)
    val item = download.request.toMediaItem().buildUpon()
    if (keySetId != null) {
      item.setDrmConfiguration(
        MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
          .setLicenseUri(meta?.licenseUrl ?: DEFAULT_LICENSE_URL)
          .setMultiSession(true)
          .setKeySetId(keySetId)
          .build(),
      )
    }
    // Offline only: no upstream, so a missing span fails instead of going to the network.
    val dataSource = CacheDataSource.Factory()
      .setCache(VideoDownloadManager.getDownloadCache(context))
      .setUpstreamDataSourceFactory(null)
      .setCacheReadDataSourceFactory(FileDataSource.Factory())
    val height = meta?.height ?: 0
    return OfflinePlayback(
      mediaSource = HlsMediaSource.Factory(dataSource).createMediaSource(item.build()),
      height = height,
      qualityName = meta?.qualityName ?: "${height}p",
      title = meta?.title.orEmpty(),
      posterUrl = meta?.posterUrl.orEmpty(),
    )
  }

  // endregion

  // region Qualities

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
    val state = stateOverride ?: downloadState(download.state)
    val progress = downloadProgress(download.state, percent)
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

/** media3 download state → `KinescopeDownload.state`. */
internal fun downloadState(state: Int): String = when (state) {
  Download.STATE_QUEUED, Download.STATE_RESTARTING -> "queued"
  Download.STATE_DOWNLOADING -> "downloading"
  Download.STATE_STOPPED -> "paused"
  Download.STATE_COMPLETED -> "completed"
  Download.STATE_FAILED -> "failed"
  Download.STATE_REMOVING -> "removed"
  else -> "queued"
}

/** 0…1 from the media3 percentage; a completed download is 1. */
internal fun downloadProgress(state: Int, percent: Int): Double =
  if (state == Download.STATE_COMPLETED) 1.0 else percent.coerceIn(0, 100) / 100.0

