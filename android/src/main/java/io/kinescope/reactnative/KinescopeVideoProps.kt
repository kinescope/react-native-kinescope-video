package io.kinescope.reactnative

import io.kinescope.sdk.player.KinescopePlayerOptions

internal data class KinescopePlaylistProp(
  val id: String,
  val title: String,
  val duration: Double,
  val posterUrl: String,
  val shareUrl: String,
)

internal data class KinescopeCustomButtonProp(
  val id: String,
  val androidIcon: String,
)

/** Props of `<KinescopeVideo />`, set by the view manager and applied in [KinescopeVideoView.commitChanges]. */
internal data class KinescopeVideoProps(
  var videoId: String = "",
  var drmAuthToken: String = "",
  var referer: String = "",
  var externalId: String = "",
  var paused: Boolean = true,
  var muted: Boolean = false,
  var volume: Float = 1f,
  var rate: Float = 1f,
  var repeat: Boolean = false,
  var quality: String = "auto",
  var textTrack: String = "",
  var startTime: Double = -1.0,
  var preload: String = "metadata",
  var controls: Boolean = true,
  var showFullscreenButton: Boolean = true,
  var pictureInPicture: Boolean = true,
  var accentColor: Int? = null,
  var doNotTrack: Boolean = false,
  var autopause: Boolean = false,
  var playInBackground: Boolean = false,
  var progressUpdateInterval: Double = 250.0,
  var offline: Boolean = false,
  var background: Boolean = false,
  var autofocus: Boolean = false,
  var showHeader: Boolean = true,
  var transparent: Boolean = false,
  var showDefaultPoster: Boolean = true,
  var showPlaybackRate: Boolean = true,
  var showChaptersButton: Boolean = true,
  var showSettingsButton: Boolean = true,
  var showSeekBar: Boolean = true,
  var showDuration: Boolean = true,
  var showPlayPauseButton: Boolean = true,
  var showSubtitlesButton: Boolean = true,
  var showAttachments: Boolean = true,
  var keepScreenOn: Boolean = false,
  var showLiveAwaitingCover: Boolean = true,
  var fullscreenOnRotate: Boolean = false,
  var videoScale: Boolean = true,
  var cast: Boolean = false,
  var maxVideoHeight: Double = 0.0,
  var audioTrack: Int = -1,
  var playlist: List<KinescopePlaylistProp> = emptyList(),
  var playlistItemId: String = "",
  var customButtons: List<KinescopeCustomButtonProp> = emptyList(),
) {
  /** Props a new player is created for. */
  fun playerKey() = listOf(videoId, drmAuthToken, referer, offline, background, autofocus)

  /** Picture-in-Picture is on in the props and in the Activity. */
  val wantsPictureInPicture: Boolean
    get() = pictureInPicture && KinescopeVideoActivityHelper.pictureInPictureEnabled

  /** Options of a new player. */
  fun playerOptions(): KinescopePlayerOptions = KinescopePlayerOptions().also { options ->
    options.referer = KinescopeGlobalConfig.effectiveReferer(referer)
    options.baseUrl = KinescopeGlobalConfig.endpoint
    options.userAgent = KinescopeGlobalConfig.userAgent
    options.drmAuthToken = drmAuthToken.takeIf { it.isNotEmpty() }
    options.autoplay = !paused
    options.muted = muted
    options.loop = repeat
    options.quality = qualityOption(quality)
    options.backgroundPlaybackAllowed = playInBackground
    options.autofocus = autofocus
    // Subtitles are loaded into the stream only when the subtitles button is on.
    options.showSubtitlesButton = true
    applyPlaybackOptions(options)
    applyChromeOptions(options)
    // A preset: turns on autoplay, muted and loop and turns off the controls.
    if (background) options.background = true
  }

  /** Options the player reads when it needs them: a change takes effect without a call. */
  fun applyPlaybackOptions(options: KinescopePlayerOptions) {
    options.externalId = externalId.takeIf { it.isNotEmpty() }
    options.startTime = startTime.takeIf { it >= 0 }
    options.dnt = doNotTrack
    options.autopause = autopause
    options.preload = preload
  }

  /** Options that `applyTemplateOptions()` applies to the chrome. */
  fun applyChromeOptions(options: KinescopePlayerOptions) {
    options.controls = controls
    options.fullscreen = showFullscreenButton
    options.showFullscreenButton = showFullscreenButton
    options.playbackRate = showPlaybackRate
    options.header = showHeader
    options.transparent = transparent
    options.showDefaultPoster = showDefaultPoster
    options.showChaptersButton = showChaptersButton
    options.showAttachments = showAttachments
    options.showLiveAwaitingCover = showLiveAwaitingCover
    options.videoScale = videoScale
    options.showCastButton = cast
    options.showPlaylistButton = playlist.isNotEmpty()
    options.pictureInPicture = wantsPictureInPicture
    options.accentColor = accentColorHex(accentColor, DEFAULT_ACCENT_COLOR)
  }

  /** A prop of [applyChromeOptions] differs from [other]. */
  fun chromeDiffers(other: KinescopeVideoProps): Boolean =
    controls != other.controls ||
      showFullscreenButton != other.showFullscreenButton ||
      accentColor != other.accentColor ||
      showPlaybackRate != other.showPlaybackRate ||
      showHeader != other.showHeader ||
      transparent != other.transparent ||
      showDefaultPoster != other.showDefaultPoster ||
      showChaptersButton != other.showChaptersButton ||
      showAttachments != other.showAttachments ||
      showLiveAwaitingCover != other.showLiveAwaitingCover ||
      videoScale != other.videoScale ||
      cast != other.cast ||
      pictureInPicture != other.pictureInPicture ||
      playlist.isEmpty() != other.playlist.isEmpty()

  private companion object {
    /** `KinescopePlayerOptions.accentColor` default of the SDK. */
    const val DEFAULT_ACCENT_COLOR = "#6161FC"
  }
}

/** `quality` prop → `KinescopePlayerOptions.quality`: `auto`, `audio` or a height such as `720`. */
internal fun qualityOption(quality: String): String {
  val normalized = quality.trim().lowercase()
  return when {
    normalized.isEmpty() || normalized == "auto" -> "auto"
    normalized.startsWith("audio") -> "audio"
    // The height is the first number: `720p`, `1080p60`.
    else -> Regex("""\d+""").find(normalized)?.value ?: "auto"
  }
}

/** `#RRGGBB` for `KinescopePlayerOptions.accentColor`; `null` keeps the SDK colour. */
internal fun accentColorHex(color: Int?, default: String): String =
  color?.let { String.format("#%06X", 0xFFFFFF and it) } ?: default
