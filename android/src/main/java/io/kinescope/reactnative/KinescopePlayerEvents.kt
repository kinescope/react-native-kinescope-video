package io.kinescope.reactnative

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.ReactContext
import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.UIManagerHelper
import io.kinescope.sdk.models.videos.KinescopeVideo

/**
 * The events of `<KinescopeVideo />`: [emit] sends one, and an [attach]ed player sends its own
 * (`onLoad`, `onProgress`, `onBuffer`, `onPlaybackStateChange`, `onQualityChange`, `onSeek`,
 * `onEnd`, `onError`).
 */
@OptIn(markerClass = [UnstableApi::class])
internal class KinescopePlayerEvents(
  private val context: ReactContext,
  /** The component view: the events go to its React tag. */
  private val view: View,
  private val listener: Listener,
) {

  /** What the player view does on these changes. */
  interface Listener {
    /** Time between two `onProgress` events, in ms. */
    val progressIntervalMs: Long
    fun onReady()
    fun onIsPlayingChanged()
    /** After the player view of the SDK handled the same change. */
    fun onTracksChanged()
  }

  private var player: Player? = null
  /** Metadata of the loaded video, for the `onLoad` and `onQualityChange` names. */
  var video: KinescopeVideo? = null

  /** Size of the picture, `0×0` until the first frame. */
  var naturalSize: VideoSize = VideoSize.UNKNOWN
    private set

  private var didEmitLoad = false
  private var isBuffering = false
  private var lastQuality: String? = null
  private var didReportDrmUnsupported = false

  private val handler = Handler(Looper.getMainLooper())

  private val progressRunnable = object : Runnable {
    override fun run() {
      emitProgress()
      handler.postDelayed(this, listener.progressIntervalMs.coerceAtLeast(16L))
    }
  }

  /** Sends the events of [player] from now on, and no more of the player before. */
  fun attach(player: Player?) {
    this.player?.let { previous ->
      // A new video or an unmounted view: the old player stops without a listener left to say so.
      if (previous.isPlaying) emitPlaying(false)
      previous.removeListener(playerListener)
    }
    handler.removeCallbacks(progressRunnable)
    this.player = player
    player?.addListener(playerListener)
    video = null
    naturalSize = VideoSize.UNKNOWN
    didEmitLoad = false
    isBuffering = false
    lastQuality = null
    didReportDrmUnsupported = false
  }

  /** A new `progressUpdateInterval` applies at once. */
  fun restartProgress() {
    if (player?.playWhenReady != true) return
    handler.removeCallbacks(progressRunnable)
    handler.post(progressRunnable)
  }

  fun emit(name: String, data: WritableMap = Arguments.createMap()) {
    val dispatcher = UIManagerHelper.getEventDispatcher(context) ?: return
    val surfaceId = UIManagerHelper.getSurfaceId(context)
    dispatcher.dispatchEvent(KinescopeVideoEvent(surfaceId, view.id, name, data))
  }

  fun emitError(message: String, code: String) {
    emit(
      KinescopeVideoEvent.EVENT_ERROR,
      Arguments.createMap().apply {
        putString("message", message)
        putString("code", code)
      },
    )
  }

  private val playerListener = object : Player.Listener {
    override fun onPlaybackStateChanged(playbackState: Int) {
      when (playbackState) {
        Player.STATE_BUFFERING -> setBuffering(true)
        Player.STATE_READY -> {
          setBuffering(false)
          emitLoadIfNeeded()
          listener.onReady()
        }
        Player.STATE_ENDED -> {
          setBuffering(false)
          handler.removeCallbacks(progressRunnable)
          emitProgress()
          emit(KinescopeVideoEvent.EVENT_END)
        }
        else -> Unit
      }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
      listener.onIsPlayingChanged()
      emitPlaying(isPlaying)
    }

    // `onProgress` goes on while the player wants to play, also while it buffers after a seek.
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
      if (playWhenReady) {
        restartProgress()
      } else {
        handler.removeCallbacks(progressRunnable)
        emitProgress()
      }
    }

    override fun onPlayerError(error: PlaybackException) {
      val isDrmError = error.errorCode in
        PlaybackException.ERROR_CODE_DRM_UNSPECIFIED..PlaybackException.ERROR_CODE_DRM_LICENSE_EXPIRED
      if (isDrmError && isEmulator) {
        // The Kinescope license server gives no usable license to the software Widevine (L3)
        // of the emulator; the SDK demo app fails the same way. The SDK retries, so report it once.
        if (didReportDrmUnsupported) return
        didReportDrmUnsupported = true
        emitError("Widevine DRM does not play in the Android emulator. Use a device.", "DRM_NOT_SUPPORTED")
        return
      }
      emitError(error.message ?: "Playback failed", error.errorCodeName)
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
      naturalSize = videoSize
      if (videoSize.height <= 0) return
      val quality = qualityName(
        videoSize.width,
        videoSize.height,
        video?.qualityMap.orEmpty().map { it.name to it.height },
      )
      if (quality != lastQuality) {
        lastQuality = quality
        emit(KinescopeVideoEvent.EVENT_QUALITY, Arguments.createMap().apply { putString("quality", quality) })
      }
    }

    override fun onPositionDiscontinuity(
      oldPosition: Player.PositionInfo,
      newPosition: Player.PositionInfo,
      reason: Int,
    ) {
      if (reason != Player.DISCONTINUITY_REASON_SEEK) return
      val seconds = newPosition.positionMs / 1000.0
      emit(
        KinescopeVideoEvent.EVENT_SEEK,
        Arguments.createMap().apply {
          putDouble("currentTime", seconds)
          putDouble("seekTime", seconds)
        },
      )
      emitProgress()
    }

    override fun onTracksChanged(tracks: Tracks) {
      // The player view of the SDK fills its track lists in the same change, and a selection
      // made before that is lost.
      handler.post { listener.onTracksChanged() }
    }
  }

  private fun emitPlaying(isPlaying: Boolean) {
    emit(KinescopeVideoEvent.EVENT_PLAYBACK_STATE, Arguments.createMap().apply { putBoolean("isPlaying", isPlaying) })
  }

  private fun emitLoadIfNeeded() {
    if (didEmitLoad) return
    val player = player ?: return
    didEmitLoad = true
    val video = video
    val qualities = Arguments.createArray().apply {
      pushString("auto")
      video?.qualityMap.orEmpty().sortedByDescending { it.height }.forEach { pushString(it.name) }
    }
    val subtitles = Arguments.createArray().apply {
      video?.subtitles.orEmpty().forEach { pushString(it.description) }
    }
    val audioTracks = Arguments.createArray().apply {
      audioTrackNames(player).forEach { pushString(it) }
    }
    emit(
      KinescopeVideoEvent.EVENT_LOAD,
      Arguments.createMap().apply {
        putDouble("duration", durationSeconds(player.duration))
        putDouble("currentTime", player.currentPosition / 1000.0)
        putDouble("naturalWidth", naturalSize.width.toDouble())
        putDouble("naturalHeight", naturalSize.height.toDouble())
        putArray("qualities", qualities)
        putArray("subtitles", subtitles)
        putArray("audioTracks", audioTracks)
      },
    )
  }

  private fun emitProgress() {
    val player = player ?: return
    emit(
      KinescopeVideoEvent.EVENT_PROGRESS,
      Arguments.createMap().apply {
        putDouble("currentTime", player.currentPosition / 1000.0)
        putDouble("playableDuration", player.bufferedPosition / 1000.0)
        putDouble("seekableDuration", durationSeconds(player.duration))
      },
    )
  }

  private fun setBuffering(buffering: Boolean) {
    if (isBuffering == buffering) return
    isBuffering = buffering
    emit(KinescopeVideoEvent.EVENT_BUFFER, Arguments.createMap().apply { putBoolean("isBuffering", buffering) })
  }

  private fun durationSeconds(durationMs: Long): Double =
    if (durationMs == C.TIME_UNSET || durationMs < 0) 0.0 else durationMs / 1000.0

  private val isEmulator: Boolean
    get() = Build.FINGERPRINT.startsWith("generic") ||
      Build.FINGERPRINT.contains("emulator") ||
      Build.HARDWARE == "goldfish" ||
      Build.HARDWARE == "ranchu" ||
      Build.PRODUCT.startsWith("sdk_") ||
      Build.PRODUCT.contains("emulator")
}

/**
 * Name of the rendition with this picture size. `quality_map` names a rendition by its height,
 * which is the long side for portrait videos.
 */
internal fun qualityName(width: Int, height: Int, qualityMap: List<Pair<String, Int>>): String =
  qualityMap.firstOrNull { (_, mapHeight) -> mapHeight == height || mapHeight == width }?.first
    ?: "${height}p"
