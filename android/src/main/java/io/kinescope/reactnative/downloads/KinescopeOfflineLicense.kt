package io.kinescope.reactnative.downloads

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DrmInitData
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import io.kinescope.reactnative.KinescopeGlobalConfig
import io.kinescope.sdk.download.DrmConfigurator
import io.kinescope.sdk.download.DrmContentProtection
import io.kinescope.sdk.player.KinescopeSecureDecoderWorkaround

/** The offline Widevine license of a protected download, one at a time. */
@OptIn(markerClass = [UnstableApi::class])
internal object KinescopeOfflineLicense {

  private const val LICENSE_TIMEOUT_MS = 20_000L

  private val mainHandler = Handler(Looper.getMainLooper())
  private var probePlayer: ExoPlayer? = null
  /** A license is being acquired: from the probe player until the license download ends. */
  private var busy = false

  /**
   * Widevine offline license, the way the SDK demo gets it: a muted probe player opens the
   * protected stream, its tracks give the PSSH, and `DrmConfigurator` downloads the license.
   */
  fun acquire(
    context: Context,
    meta: KinescopeDownloadMeta,
    licenseUrl: String,
    callback: (Result<ByteArray>) -> Unit,
  ) {
    if (busy) {
      callback(Result.failure(KinescopeDownloadException("BUSY", "Another protected download is starting")))
      return
    }
    busy = true
    // The timeouts of this call only: `finish` must not cancel those of a later one.
    val token = Any()
    var finished = false
    var licenseRequested = false
    fun finish(result: Result<ByteArray>) {
      if (finished) return
      finished = true
      busy = false
      mainHandler.removeCallbacksAndMessages(token)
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
        }, token, SystemClock.uptimeMillis() + 1000)
      }
    })
    mainHandler.postAtTime({
      finish(Result.failure(KinescopeDownloadException("DRM_LICENSE_TIMEOUT", "Timed out waiting for the DRM license")))
    }, token, SystemClock.uptimeMillis() + LICENSE_TIMEOUT_MS)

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
}
