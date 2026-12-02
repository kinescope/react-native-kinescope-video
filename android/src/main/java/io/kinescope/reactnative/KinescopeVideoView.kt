package io.kinescope.reactnative

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.UIManagerHelper
import io.kinescope.sdk.chapters.KinescopeChaptersView
import io.kinescope.sdk.download.VideoDownloadManager
import io.kinescope.sdk.models.videos.KinescopeVideo
import io.kinescope.sdk.player.KinescopeCastSession
import io.kinescope.sdk.player.KinescopeDrmNotSupportedException
import io.kinescope.sdk.player.KinescopePictureInPictureSession
import io.kinescope.sdk.player.KinescopePlayerOptions
import io.kinescope.sdk.player.KinescopeVideoPlayer
import io.kinescope.sdk.playlist.KinescopePlaylistItem
import io.kinescope.sdk.settings.KinescopeSettingsView
import io.kinescope.sdk.view.KinescopeCaptionsSearchView
import io.kinescope.sdk.view.KinescopePlayerView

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
}

/**
 * The native player behind `<KinescopeVideo />`: a [KinescopePlayerView] driven by a [KinescopeVideoPlayer].
 */
@OptIn(markerClass = [UnstableApi::class])
class KinescopeVideoView(private val reactContext: ThemedReactContext) : FrameLayout(reactContext) {

  internal val props = KinescopeVideoProps()
  /** Props already pushed to the player, to apply only what changed. */
  private var applied: KinescopeVideoProps? = null

  private val inlinePlayerView = KinescopePlayerView(reactContext)
  private var player: KinescopeVideoPlayer? = null
  private var video: KinescopeVideo? = null

  private var fullscreenDialog: Dialog? = null
  private var fullscreenPlayerView: KinescopePlayerView? = null
  private var orientationBeforeFullscreen: Int? = null
  private var fullscreenByRotation = false

  private var castSession: KinescopeCastSession? = null
  private var pictureInPictureSession: KinescopePictureInPictureSession? = null
  /** The player view over the whole Activity window while in Picture-in-Picture. */
  private var pipPlayerView: KinescopePlayerView? = null
  private var pipOverlay: FrameLayout? = null
  /** This player asked for PiP: it moves to the overlay once the window is in PiP. */
  private var pipRequested = false

  private var didEmitLoad = false
  private var isBuffering = false
  private var lastQuality: String? = null
  private var naturalSize: VideoSize = VideoSize.UNKNOWN
  private var pendingTextTrack = false
  private var pendingAudioTrack = false
  private var didReportDrmUnsupported = false
  /** Quality of a downloaded video: the SDK has no metadata to label it. */
  private var offlineQuality: Pair<Int, String>? = null
  private var offlineTitle: String? = null
  /** Posters `hideLivePosterBeforeFirstFrame` hid, until the first frame. */
  private val hiddenLivePosters = mutableListOf<View>()
  private var didRenderFirstFrame = false
  private var keepsLivePoster = false

  private val handler = Handler(Looper.getMainLooper())

  private val progressRunnable = object : Runnable {
    override fun run() {
      emitProgress()
      handler.postDelayed(this, props.progressUpdateInterval.toLong().coerceAtLeast(16L))
    }
  }

  private val activePlayerView: KinescopePlayerView
    get() = pipPlayerView ?: fullscreenPlayerView ?: inlinePlayerView

  private val allPlayerViews: List<KinescopePlayerView>
    get() = listOfNotNull(inlinePlayerView, fullscreenPlayerView, pipPlayerView)

  init {
    setBackgroundColor(android.graphics.Color.BLACK)
    addView(inlinePlayerView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    configurePlayerView(inlinePlayerView)
  }

  // region Layout

  // Fabric lays out only the React views: a layout the native children ask for would wait for
  // a later frame. It runs before the next draw instead, so nothing is drawn with a stale size
  // (the SDK spinner takes its rotation pivot from the size it has when first drawn).
  private var layoutPending = false

  private val measureAndLayout = Runnable {
    layoutPending = false
    measure(
      MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
      MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
    )
    layout(left, top, right, bottom)
  }

  private val layoutBeforeDraw = android.view.ViewTreeObserver.OnPreDrawListener {
    if (layoutPending) {
      measureAndLayout.run()
    }
    val redraw = fixChromeBeforeDraw()
    if (redraw && layoutPending) {
      measureAndLayout.run()
    }
    // `false` skips this frame: the next one is drawn with the right chrome.
    !redraw
  }

  /** The fullscreen dialog is another window with its own draw pass. */
  private val fullscreenChromeBeforeDraw = android.view.ViewTreeObserver.OnPreDrawListener {
    !fixChromeBeforeDraw()
  }

  /** @return `true` when the chrome changed and the frame has to be drawn again. */
  private fun fixChromeBeforeDraw(): Boolean {
    var redraw = enforceChromeFlags()
    allPlayerViews.forEach {
      if (hideLivePosterBeforeFirstFrame(it)) redraw = true
      if (hideStaleLiveBadge(it)) redraw = true
    }
    return redraw
  }

  /**
   * The SDK shows the Live badge for a broadcast and never hides it: a video loaded into the
   * same view after a broadcast would keep it.
   */
  private fun hideStaleLiveBadge(view: KinescopePlayerView): Boolean {
    val video = player?.getVideo() ?: return false
    if (video.isLive || video.live != null) return false
    val badge = view.findViewById<View>(io.kinescope.sdk.R.id.live_data_ll) ?: return false
    if (badge.visibility != View.VISIBLE) return false
    badge.visibility = View.GONE
    return true
  }

  /**
   * `applyTemplateOptions()` and `refreshPlayerChrome()` reset the `show*` flags from
   * `controls` (`syncLegacyChromeFlags`), and the SDK calls them itself too. The flags of the
   * props are put back before each draw, and the chrome is laid out again with
   * `setIsFullscreen`, which keeps the view's own state and does not reset them.
   */
  private fun enforceChromeFlags(): Boolean {
    val player = player ?: return false
    val options = player.kinescopePlayerOptions
    val controls = props.controls
    val playPause = controls && props.showPlayPauseButton
    val seekBar = controls && props.showSeekBar
    val duration = controls && props.showDuration
    val settings = controls && props.showSettingsButton
    // Subtitles go into the stream only when the button is on while the video loads.
    val subtitles = props.showSubtitlesButton || player.getVideo() == null
    if (options.showPlayPauseButton == playPause &&
      options.showSeekBar == seekBar &&
      options.showDuration == duration &&
      options.showOptionsButton == settings &&
      options.showSubtitlesButton == subtitles
    ) {
      return false
    }
    options.showPlayPauseButton = playPause
    options.showSeekBar = seekBar
    options.showDuration = duration
    options.showOptionsButton = settings
    options.showSubtitlesButton = subtitles
    inlinePlayerView.setIsFullscreen(false)
    fullscreenPlayerView?.setIsFullscreen(true)
    pipPlayerView?.setIsFullscreen(false)
    return true
  }

  /**
   * A broadcast on air that starts by itself: the SDK shows the default poster, then the
   * video poster with the live badge, then the first frame. The poster stays hidden until
   * the first frame instead, like in the web player.
   */
  private fun hideLivePosterBeforeFirstFrame(view: KinescopePlayerView): Boolean {
    // `starts_at` passed or missing does not mean the broadcast is on air: after a playback
    // error before the first frame the poster stays, or the view would be left black.
    if (keepsLivePoster) return false
    val poster = view.findViewById<View>(io.kinescope.sdk.R.id.poster_iv) ?: return false
    if (poster.visibility != View.VISIBLE) return false
    val player = player ?: return false
    val video = player.getVideo() ?: return false
    val exoPlayer = player.exoPlayer ?: return false
    if (!video.isLive || !exoPlayer.playWhenReady || KinescopeMappings.isLiveNotStarted(video.live?.startsAt)) {
      return false
    }
    poster.visibility = View.GONE
    hiddenLivePosters.add(poster)
    return true
  }

  /** A live stream failed before its first frame: the posters hidden for it come back. */
  private fun restoreLivePosters() {
    keepsLivePoster = true
    hiddenLivePosters.forEach { it.visibility = View.VISIBLE }
    hiddenLivePosters.clear()
  }

  /**
   * The SDK has the awaiting cover and the start date line but never shows them by itself:
   * they are shown here for a broadcast that has not started, like the SDK demo app does.
   * The cover is a no-op with `showLiveAwaitingCover={false}`.
   */
  private fun showLiveAwaitingCoverIfNeeded(view: KinescopePlayerView) {
    val video = player?.getVideo() ?: return
    val startsAt = video.live?.startsAt
    if (video.isLive && KinescopeMappings.isLiveNotStarted(startsAt)) {
      view.showLiveAwaitingCover()
      startsAt?.let { view.showLiveStartDate(it) }
    }
  }

  /** The screen stays on while the video plays, and all the time with `keepScreenOn`. */
  private fun updateKeepScreenOn() {
    val on = props.keepScreenOn || player?.exoPlayer?.isPlaying == true
    keepScreenOn = on
    fullscreenPlayerView?.keepScreenOn = on
  }

  @Suppress("SENSELESS_COMPARISON")
  override fun requestLayout() {
    super.requestLayout()
    // Called from the View constructor too, before the fields are set.
    if (measureAndLayout == null || layoutPending) return
    layoutPending = true
    post(measureAndLayout)
  }

  /**
   * Fabric sets the frame with `layout()` and never calls `measure()`, so the player view would
   * keep the size of an earlier pass: an off-centre spinner on the first frame, a control bar
   * laid out for the rotated screen after fullscreen. Measure it with the real size every time.
   */
  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    val width = right - left
    val height = bottom - top
    for (index in 0 until childCount) {
      val child = getChildAt(index)
      if (child.measuredWidth != width || child.measuredHeight != height || child.isLayoutRequested) {
        if (child.width != width || child.height != height) scheduleChromeSettle()
        child.measure(
          MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
        )
      }
      child.layout(0, 0, width, height)
    }
  }

  /**
   * A new size (a rotated screen) makes the SDK switch between the mobile and the wide chrome in
   * `onSizeChanged`, in the middle of the layout pass. The control bar asks for a new layout then,
   * but the request stops at the player view, which is still being laid out, so the bar keeps the
   * measurements of the other chrome: a short seek bar, buttons in the middle, no "⋯" button.
   * Once the size settles, the chrome is chosen again and the whole player tree measured anew.
   */
  private val settleChrome = Runnable {
    if (fullscreenPlayerView == null) {
      inlinePlayerView.setIsFullscreen(false)
    }
    forceLayoutTree(inlinePlayerView)
    measureAndLayout.run()
  }

  private fun scheduleChromeSettle() {
    removeCallbacks(settleChrome)
    postDelayed(settleChrome, CHROME_SETTLE_MS)
  }

  private fun forceLayoutTree(view: View) {
    view.forceLayout()
    if (view is ViewGroup) {
      for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
    }
  }

  override fun onConfigurationChanged(newConfig: android.content.res.Configuration?) {
    super.onConfigurationChanged(newConfig)
    scheduleChromeSettle()
  }

  // endregion

  // region Props

  fun commitChanges() {
    setBackgroundColor(if (props.transparent) android.graphics.Color.TRANSPARENT else android.graphics.Color.BLACK)
    val previous = applied
    if (player == null || previous == null || previous.playerKey() != props.playerKey()) {
      createPlayer()
      return
    }
    applyRuntimeProps(previous)
  }

  private fun createPlayer() {
    releasePlayer()
    applied = props.copy()

    if (props.videoId.isBlank()) {
      return
    }

    val options = KinescopePlayerOptions().apply {
      referer = KinescopeGlobalConfig.effectiveReferer(props.referer)
      baseUrl = KinescopeGlobalConfig.endpoint
      userAgent = KinescopeGlobalConfig.userAgent
      drmAuthToken = props.drmAuthToken.takeIf { it.isNotEmpty() }
      externalId = props.externalId.takeIf { it.isNotEmpty() }
      startTime = props.startTime.takeIf { it >= 0 }
      autoplay = !props.paused
      muted = props.muted
      loop = props.repeat
      preload = props.preload
      quality = qualityOption(props.quality)
      dnt = props.doNotTrack
      autopause = props.autopause
      backgroundPlaybackAllowed = props.playInBackground
      autofocus = props.autofocus
      // Subtitles are loaded into the stream only when the subtitles button is on.
      showSubtitlesButton = true
      applyOptionProps(this)
      // A preset: turns on autoplay, muted and loop and turns off the controls.
      if (props.background) background = true
    }

    val player = KinescopeVideoPlayer(reactContext, options)
    this.player = player
    player.exoPlayer?.addListener(playerListener)
    inlinePlayerView.setPlayer(player)
    inlinePlayerView.applyTemplateOptions()
    applyPlayerViewProps()
    applyVolume()
    applyRate()
    applyMaxVideoHeight()
    attachSessions()
    enforceChromeFlags()
    updateKeepScreenOn()

    emit(KinescopeVideoEvent.EVENT_LOAD_START)

    if (props.offline) {
      playOffline(player)
      return
    }

    player.loadVideo(
      props.videoId,
      onSuccess = { loaded ->
        if (this.player !== player) return@loadVideo
        video = loaded
        allPlayerViews.forEach {
          it.applyTemplateOptions()
          showLiveAwaitingCoverIfNeeded(it)
        }
        applyPlayerViewProps()
        applyVolume()
        applyRate()
        pendingTextTrack = true
        pendingAudioTrack = true
        applyTextTrack()
        applyAudioTrack()
      },
      onFailed = { error ->
        if (this.player !== player) return@loadVideo
        val code = if (error is KinescopeDrmNotSupportedException) "DRM_NOT_SUPPORTED" else "LOAD_FAILED"
        emitError(error?.message ?: "Video failed to load", code)
      },
    )
  }

  /**
   * A downloaded video plays from the download cache, the way the SDK demo does it: the SDK
   * has no offline source of its own.
   */
  private fun playOffline(player: KinescopeVideoPlayer) {
    KinescopeDownloads.init(reactContext)
    val download = KinescopeDownloads.completedDownload(props.videoId)
    val exoPlayer = player.exoPlayer
    if (download == null || exoPlayer == null) {
      emitError("The video is not downloaded", "NOT_DOWNLOADED")
      return
    }
    val meta = KinescopeDownloadMeta.fromRequestData(download.request.data)
    val keySetId = KinescopeDownloads.offlineKeySetId(download)
    val itemBuilder = download.request.toMediaItem().buildUpon()
    if (keySetId != null) {
      itemBuilder.setDrmConfiguration(
        MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
          .setLicenseUri(meta?.licenseUrl ?: "https://license.kinescope.io/")
          .setMultiSession(true)
          .setKeySetId(keySetId)
          .build(),
      )
    }
    // Offline only: no upstream, so a missing span fails instead of going to the network.
    val dataSourceFactory = CacheDataSource.Factory()
      .setCache(VideoDownloadManager.getDownloadCache(reactContext))
      .setUpstreamDataSourceFactory(null)
      .setCacheReadDataSourceFactory(FileDataSource.Factory())
    val height = meta?.height ?: 0
    if (height > 0) {
      offlineQuality = height to (meta?.qualityName ?: "${height}p")
      player.setQualityNamesByHeight(mapOf(height to offlineQuality!!.second))
      allPlayerViews.forEach(::applyOfflineQuality)
    }
    // The SDK shows the title of its own video only: with none, the view would keep the last one.
    offlineTitle = meta?.title.orEmpty()
    allPlayerViews.forEach(::applyOfflineTitle)
    meta?.posterUrl?.takeIf { it.isNotEmpty() }?.let { inlinePlayerView.showPoster(it) }
    exoPlayer.setMediaSource(HlsMediaSource.Factory(dataSourceFactory).createMediaSource(itemBuilder.build()))
    player.applyPlaybackOptions()
    applyVolume()
    exoPlayer.playWhenReady = !props.paused
    exoPlayer.prepare()
  }

  private fun applyOfflineTitle(view: KinescopePlayerView) {
    val title = offlineTitle ?: return
    view.findViewById<TextView>(io.kinescope.sdk.R.id.kinescope_title)?.apply {
      text = title
      isVisible = props.showHeader && title.isNotEmpty()
    }
    view.findViewById<TextView>(io.kinescope.sdk.R.id.kinescope_author)?.apply {
      text = ""
      isVisible = false
    }
  }

  private fun applyOfflineQuality(view: KinescopePlayerView) {
    val (height, name) = offlineQuality ?: return
    view.setQualityNamesByHeight(mapOf(height to name))
    view.setVideoQualityVariant(height)
  }

  /** Options that `applyTemplateOptions()` applies to the chrome. */
  private fun applyOptionProps(options: KinescopePlayerOptions) {
    options.controls = props.controls
    options.fullscreen = props.showFullscreenButton
    options.showFullscreenButton = props.showFullscreenButton
    options.playbackRate = props.showPlaybackRate
    options.header = props.showHeader
    options.transparent = props.transparent
    options.showDefaultPoster = props.showDefaultPoster
    options.showChaptersButton = props.showChaptersButton
    options.showAttachments = props.showAttachments
    options.showLiveAwaitingCover = props.showLiveAwaitingCover
    options.videoScale = props.videoScale
    options.showCastButton = props.cast
    options.showPlaylistButton = props.playlist.isNotEmpty()
    options.pictureInPicture = props.pictureInPicture && KinescopeVideoActivityHelper.pictureInPictureEnabled
    options.accentColor = KinescopeMappings.accentColor(props.accentColor, DEFAULT_ACCENT_COLOR)
  }

  private fun applyRuntimeProps(previous: KinescopeVideoProps) {
    val player = player ?: return
    val options = player.kinescopePlayerOptions

    options.externalId = props.externalId.takeIf { it.isNotEmpty() }
    options.startTime = props.startTime.takeIf { it >= 0 }
    options.dnt = props.doNotTrack
    options.autopause = props.autopause
    options.preload = props.preload

    var refreshTemplate = false
    if (previous.repeat != props.repeat) {
      options.loop = props.repeat
      refreshTemplate = true
    }
    val chromeChanged = previous.controls != props.controls ||
      previous.showFullscreenButton != props.showFullscreenButton ||
      previous.accentColor != props.accentColor ||
      previous.showPlaybackRate != props.showPlaybackRate ||
      previous.showHeader != props.showHeader ||
      previous.transparent != props.transparent ||
      previous.showDefaultPoster != props.showDefaultPoster ||
      previous.showChaptersButton != props.showChaptersButton ||
      previous.showAttachments != props.showAttachments ||
      previous.showLiveAwaitingCover != props.showLiveAwaitingCover ||
      previous.videoScale != props.videoScale ||
      previous.cast != props.cast ||
      previous.pictureInPicture != props.pictureInPicture ||
      previous.playlist.isEmpty() != props.playlist.isEmpty()
    if (chromeChanged) {
      applyOptionProps(options)
      refreshTemplate = true
    }
    if (previous.quality != props.quality) {
      options.quality = qualityOption(props.quality)
      refreshTemplate = true
    }
    if (refreshTemplate) {
      allPlayerViews.forEach {
        it.applyTemplateOptions()
        applyOfflineTitle(it)
      }
      applyVolume()
    }
    if (previous.cast != props.cast || previous.pictureInPicture != props.pictureInPicture) {
      attachSessions()
    }
    if (previous.playlist != props.playlist ||
      previous.playlistItemId != props.playlistItemId ||
      previous.customButtons != props.customButtons
    ) {
      applyPlayerViewProps()
    }
    if (previous.muted != props.muted || previous.volume != props.volume) {
      options.muted = props.muted
      applyVolume()
    }
    if (previous.rate != props.rate) {
      applyRate()
    }
    if (previous.maxVideoHeight != props.maxVideoHeight) {
      applyMaxVideoHeight()
    }
    if (previous.textTrack != props.textTrack) {
      pendingTextTrack = true
      applyTextTrack()
    }
    if (previous.audioTrack != props.audioTrack) {
      pendingAudioTrack = true
      applyAudioTrack()
    }
    if (previous.playInBackground != props.playInBackground) {
      options.backgroundPlaybackAllowed = props.playInBackground
      bindLifecycle()
    }
    if (previous.fullscreenOnRotate != props.fullscreenOnRotate) {
      updateRotationListener()
    }
    if (previous.keepScreenOn != props.keepScreenOn) {
      updateKeepScreenOn()
    }
    enforceChromeFlags()
    if (previous.paused != props.paused) {
      if (props.paused) player.pause() else player.play()
    }
    if (previous.progressUpdateInterval != props.progressUpdateInterval && player.exoPlayer?.playWhenReady == true) {
      restartProgress()
    }

    applied = props.copy()
  }

  /** Callbacks of a player view: the inline one and the fullscreen one get the same. */
  private fun configurePlayerView(view: KinescopePlayerView) {
    view.onFullscreenButtonCallback = { toggleFullscreen() }
    view.onPlaylistItemSelected = { item ->
      emit(KinescopeVideoEvent.EVENT_PLAYLIST_ITEM_SELECT, Arguments.createMap().apply { putString("id", item.id) })
    }
    view.onAttachmentSelected = { attachment ->
      emit(
        KinescopeVideoEvent.EVENT_ATTACHMENT_PRESS,
        Arguments.createMap().apply {
          putString("id", attachment.id)
          putString("title", attachment.title)
          putString("url", attachment.url)
          putString("filename", attachment.filename)
        },
      )
    }
    view.onPlaybackStallListener = { message -> emitError(message, "PLAYBACK_STALLED") }
    view.setAnalyticsCallback { event, data ->
      if (KinescopeModuleEvents.analyticsEnabled) {
        KinescopeModuleEvents.onAnalyticsEvent?.invoke(
          Arguments.createMap().apply {
            putString("event", event)
            putString("data", data)
          },
        )
      }
    }
  }

  /** Playlist and custom buttons, which the player views keep themselves. */
  private fun applyPlayerViewProps() {
    val items = props.playlist.map {
      KinescopePlaylistItem(
        id = it.id,
        title = it.title,
        durationSeconds = it.duration.takeIf { duration -> duration > 0 },
        posterUrl = it.posterUrl.ifEmpty { null },
        shareUrl = it.shareUrl.ifEmpty { null },
      )
    }
    val buttons = props.customButtons.mapNotNull { button ->
      @SuppressLint("DiscouragedApi")
      val icon = reactContext.resources.getIdentifier(button.androidIcon, "drawable", reactContext.packageName)
      if (icon == 0) null else button.id to icon
    }
    allPlayerViews.forEach { view ->
      view.setPlaylistItems(items, props.playlistItemId.ifEmpty { null })
      view.configureChrome {
        clearButtons()
        buttons.forEach { (id, icon) ->
          addButton(id, icon) {
            emit(KinescopeVideoEvent.EVENT_CUSTOM_BUTTON_PRESS, Arguments.createMap().apply { putString("id", id) })
          }
        }
      }
    }
  }

  private fun qualityOption(quality: String): String = KinescopeMappings.qualityOption(quality)

  private fun applyVolume() {
    val muted = props.muted || props.background
    player?.exoPlayer?.volume = if (muted) 0f else props.volume.coerceIn(0f, 1f)
  }

  private fun applyRate() {
    if (props.rate > 0f) {
      player?.setPlaybackSpeed(props.rate)
    }
  }

  private fun applyMaxVideoHeight() {
    val exoPlayer = player?.exoPlayer ?: return
    val builder = exoPlayer.trackSelectionParameters.buildUpon()
    if (props.maxVideoHeight > 0) {
      builder.setMaxVideoSize(Int.MAX_VALUE, props.maxVideoHeight.toInt())
    } else {
      builder.clearVideoSizeConstraints()
    }
    exoPlayer.trackSelectionParameters = builder.build()
  }

  /** Selects the subtitle track by title or language once the tracks are known. */
  private fun applyTextTrack() {
    val exoPlayer = player?.exoPlayer ?: return
    if (!pendingTextTrack || (video == null && !props.offline)) return
    when (val wanted = props.textTrack.trim()) {
      "" -> pendingTextTrack = false
      "off" -> {
        pendingTextTrack = false
        activePlayerView.disableSubtitles()
      }
      else -> {
        val language = video?.subtitles
          ?.firstOrNull { it.description == wanted || it.language.equals(wanted, ignoreCase = true) }
          ?.language ?: wanted
        // The same list and order as the subtitles menu of the SDK: text tracks without forced ones.
        val tracks = exoPlayer.currentTracks.groups
          .filter { it.type == C.TRACK_TYPE_TEXT }
          .flatMap { group ->
            (0 until group.length)
              .map { group.getTrackFormat(it) }
              .filter { it.selectionFlags and C.SELECTION_FLAG_FORCED == 0 }
          }
        val index = tracks.indexOfFirst { format ->
          format.label == wanted || format.language.equals(language, ignoreCase = true)
        }
        if (index < 0) return // Not loaded yet: retried on the next tracks change.
        pendingTextTrack = false
        // The SDK keeps its own subtitle choice and re-applies it on every tracks change,
        // so the track is picked the way the settings menu picks it.
        selectSettingsOption(KinescopeSettingsView.Parameter.Subtitles, index)
      }
    }
  }

  private fun audioTrackNames(): List<String> {
    val exoPlayer = player?.exoPlayer ?: return emptyList()
    val names = exoPlayer.currentTracks.groups
      .filter { it.type == C.TRACK_TYPE_AUDIO }
      .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
      .mapIndexed { index, format -> format.label ?: format.language ?: "Track ${index + 1}" }
    return if (names.size > 1) names else emptyList()
  }

  private fun applyAudioTrack() {
    if (!pendingAudioTrack) return
    if (props.audioTrack < 0) {
      pendingAudioTrack = false
      return
    }
    val count = audioTrackNames().size
    if (count == 0) return // Not loaded yet: retried on the next tracks change.
    pendingAudioTrack = false
    if (props.audioTrack < count) {
      selectSettingsOption(KinescopeSettingsView.Parameter.AudioTracks, props.audioTrack)
    }
  }

  /** Selects an option the way the settings menu of the player does. */
  private fun selectSettingsOption(parameter: KinescopeSettingsView.Parameter, optionId: Int) {
    activePlayerView.settingsMenu?.onOptionSelected?.invoke(parameter, optionId)
  }

  /**
   * Pauses in the background unless `playInBackground` or Picture-in-Picture keeps it going.
   * Also replaces the binding of the PiP session, which ignores `playInBackground` and
   * releases the player with the Activity.
   */
  private fun bindLifecycle() {
    val player = player ?: return
    val activity = reactContext.currentActivity ?: return
    val lifecycle = (activity as? LifecycleOwner)?.lifecycle ?: return
    player.bindLifecycle(
      lifecycle = lifecycle,
      isPipActive = { Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode },
      backgroundPlaybackAllowed = props.playInBackground,
      // The component releases the player when React removes it.
      releaseOnDestroy = false,
    )
  }

  /** Google Cast and Picture-in-Picture need the Activity. */
  private fun attachSessions() {
    val activity = reactContext.currentActivity as? AppCompatActivity
    val player = player

    if (props.cast && activity != null && player != null && castSession == null) {
      castSession = try {
        KinescopeCastSession(
          activity = activity,
          playerView = { activePlayerView },
          player = { player },
          additionalPlayerViews = { listOfNotNull(fullscreenPlayerView) },
        ).also { it.attach() }
      } catch (_: Exception) {
        null // Google Play services or the Cast framework are not available.
      }
    } else if (!props.cast) {
      castSession?.release()
      castSession = null
    }

    val wantsPip = props.pictureInPicture && KinescopeVideoActivityHelper.pictureInPictureEnabled
    if (wantsPip && activity != null && player != null && pictureInPictureSession == null) {
      val session = KinescopePictureInPictureSession(
        activity = activity,
        playerView = { activePlayerView },
        player = { player },
        additionalPlayerViews = { listOfNotNull(fullscreenPlayerView) },
      )
      session.onEnteringPip = {
        pipRequested = true
        emitPictureInPicture(true)
      }
      session.onExitingPip = {
        pipRequested = false
        unhostPictureInPicture()
        emitPictureInPicture(false)
      }
      session.attach()
      pictureInPictureSession = session
      sharePictureInPictureButton()
      // The SDK waits for a layout of the inline view before it asks for PiP: the player
      // moves only once the window is in PiP.
      KinescopeVideoActivityHelper.register(session) { inPictureInPicture ->
        if (inPictureInPicture && pipRequested) hostPictureInPicture()
      }
    } else if (!wantsPip && pictureInPictureSession != null) {
      detachPictureInPicture()
    }
    bindLifecycle()
  }

  /** The SDK session sets the PiP button of the views it sees on attach: the later ones get it here. */
  private fun sharePictureInPictureButton() {
    val callback = allPlayerViews.firstNotNullOfOrNull { it.onPictureInPictureButtonCallback } ?: return
    allPlayerViews.forEach { it.onPictureInPictureButtonCallback = callback }
  }

  private fun detachPictureInPicture() {
    val session = pictureInPictureSession ?: return
    pictureInPictureSession = null
    pipRequested = false
    KinescopeVideoActivityHelper.unregister(session)
    session.detach()
  }

  /**
   * In Picture-in-Picture the system shows the whole Activity window scaled down, laid out by
   * React Native as the app screen: the status bar margin, the views around the player. For the
   * PiP time the player moves to a black view over the whole window, like the fullscreen dialog.
   * Called before the SDK session hears of PiP, so it prepares this view for it.
   */
  private fun hostPictureInPicture() {
    if (pipPlayerView != null) return
    val player = player ?: return
    val activity = reactContext.currentActivity ?: return
    val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    // The dialog is a window of its own: PiP shows the Activity window.
    exitFullscreen()

    val pipView = KinescopePlayerView(activity)
    configurePlayerView(pipView)
    val overlay = FrameLayout(activity).apply {
      setBackgroundColor(android.graphics.Color.BLACK)
      // Touches must not reach the React views under it while the PiP window opens.
      isClickable = true
      addView(pipView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    content.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    pipOverlay = overlay
    pipPlayerView = pipView
    KinescopePlayerView.switchTargetView(inlinePlayerView, pipView, player)
    pipView.applyTemplateOptions()
    applyOfflineQuality(pipView)
    applyOfflineTitle(pipView)
    applyVolume()
    applyPlayerViewProps()
  }

  private fun unhostPictureInPicture() {
    val pipView = pipPlayerView ?: return
    val overlay = pipOverlay
    pipPlayerView = null
    pipOverlay = null
    player?.let { KinescopePlayerView.switchTargetView(pipView, inlinePlayerView, it) }
    // The SDK looks for a closed PiP window in a post on this view: the view goes after it.
    handler.post { (overlay?.parent as? ViewGroup)?.removeView(overlay) }
  }

  private fun emitPictureInPicture(active: Boolean) {
    emit(KinescopeVideoEvent.EVENT_PICTURE_IN_PICTURE, Arguments.createMap().apply { putBoolean("isActive", active) })
  }

  // endregion

  // region Commands

  fun play() {
    player?.play()
  }

  fun pause() {
    player?.pause()
  }

  fun seek(seconds: Double) {
    player?.seekToPosition((seconds * 1000).toLong())
  }

  fun seekBy(seconds: Double) {
    // `KinescopeVideoPlayer.seekTo` is relative to the current position.
    player?.seekTo((seconds * 1000).toLong())
  }

  fun enterFullscreen() {
    if (fullscreenDialog != null) return
    val player = player ?: return
    val activity = reactContext.currentActivity ?: return
    if (activity.isFinishing) return

    val fullscreenView = KinescopePlayerView(activity)
    configurePlayerView(fullscreenView)

    val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    dialog.setContentView(
      fullscreenView,
      ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
    dialog.setOnCancelListener { exitFullscreen() }
    dialog.show()
    dialog.window?.let { window ->
      WindowCompat.setDecorFitsSystemWindows(window, false)
      WindowInsetsControllerCompat(window, window.decorView).apply {
        hide(WindowInsetsCompat.Type.systemBars())
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      }
    }

    fullscreenDialog = dialog
    fullscreenPlayerView = fullscreenView
    KinescopePlayerView.switchTargetView(inlinePlayerView, fullscreenView, player)
    fullscreenView.setIsFullscreen(true)
    sharePictureInPictureButton()
    // A new view starts from the SDK defaults: the chrome props have to be applied to it too.
    fullscreenView.applyTemplateOptions()
    showLiveAwaitingCoverIfNeeded(fullscreenView)
    applyOfflineQuality(fullscreenView)
    applyOfflineTitle(fullscreenView)
    applyVolume()
    applyPlayerViewProps()
    lockOrientationForFullscreen(activity)
    fullscreenView.viewTreeObserver.addOnPreDrawListener(fullscreenChromeBeforeDraw)
    updateKeepScreenOn()
    emit(KinescopeVideoEvent.EVENT_FULLSCREEN, Arguments.createMap().apply { putBoolean("isFullscreen", true) })
  }

  fun exitFullscreen() {
    val dialog = fullscreenDialog ?: return
    val fullscreenView = fullscreenPlayerView
    fullscreenView?.viewTreeObserver?.removeOnPreDrawListener(fullscreenChromeBeforeDraw)
    fullscreenView?.keepScreenOn = false
    fullscreenDialog = null
    fullscreenPlayerView = null
    fullscreenByRotation = false

    player?.let { KinescopePlayerView.switchTargetView(fullscreenView, inlinePlayerView, it) }
    inlinePlayerView.setIsFullscreen(false)
    dialog.setOnCancelListener(null)
    dialog.dismiss()
    restoreOrientation()
    // The screen turns back after the dialog closes: lay the inline chrome out for the final size.
    post(measureAndLayout)
    postDelayed(measureAndLayout, ORIENTATION_SETTLE_MS)
    scheduleChromeSettle()
    emit(KinescopeVideoEvent.EVENT_FULLSCREEN, Arguments.createMap().apply { putBoolean("isFullscreen", false) })
  }

  private fun toggleFullscreen() {
    if (fullscreenDialog == null) enterFullscreen() else exitFullscreen()
  }

  private val isPortraitContent: Boolean
    get() = naturalSize.width in 1 until naturalSize.height

  /** Landscape videos turn to landscape. Portrait videos keep the current orientation. */
  private fun lockOrientationForFullscreen(activity: Activity) {
    if (isPortraitContent) return
    orientationBeforeFullscreen = activity.requestedOrientation
    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
  }

  private fun restoreOrientation() {
    val previous = orientationBeforeFullscreen ?: return
    orientationBeforeFullscreen = null
    reactContext.currentActivity?.requestedOrientation = previous
  }

  /** Fullscreen on rotate: the device angle decides, the Activity orientation stays as the app set it. */
  private val rotationListener by lazy {
    object : OrientationEventListener(reactContext) {
      override fun onOrientationChanged(degrees: Int) {
        if (degrees == ORIENTATION_UNKNOWN || isPortraitContent || player == null) return
        val systemLocked = Settings.System.getInt(
          reactContext.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1,
        ) == 0
        if (systemLocked) return
        val landscape = degrees in 60..120 || degrees in 240..300
        val portrait = degrees <= 20 || degrees >= 340 || degrees in 160..200
        if (landscape && fullscreenDialog == null) {
          enterFullscreen()
          fullscreenByRotation = fullscreenDialog != null
        } else if (portrait && fullscreenByRotation) {
          exitFullscreen()
        }
      }
    }
  }

  private fun updateRotationListener() {
    if (props.fullscreenOnRotate && player != null && rotationListener.canDetectOrientation()) {
      rotationListener.enable()
    } else {
      rotationListener.disable()
    }
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    viewTreeObserver.addOnPreDrawListener(layoutBeforeDraw)
    updateRotationListener()
  }

  override fun onDetachedFromWindow() {
    viewTreeObserver.removeOnPreDrawListener(layoutBeforeDraw)
    removeCallbacks(settleChrome)
    rotationListener.disable()
    super.onDetachedFromWindow()
  }

  /**
   * The menus belong to the view, which outlives the player: an open subtitles, chapters or
   * playlist menu would stay on screen with the items of the previous video.
   */
  private fun dismissMenus(view: KinescopePlayerView) {
    view.settingsMenu?.dismiss()
    view.dismissPlaylistMenu()
    view.findViewById<KinescopeChaptersView>(io.kinescope.sdk.R.id.chapters_menu)?.dismiss()
    view.findViewById<KinescopeCaptionsSearchView>(io.kinescope.sdk.R.id.captions_search_overlay)?.let { search ->
      if (search.hasFocus()) {
        reactContext.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
          ?.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
      }
      search.dismiss()
    }
  }

  /** Stops playback and drops the player. Called when React removes the view. */
  fun destroy() {
    releasePlayer()
    applied = null
  }

  private fun releasePlayer() {
    // A new video or an unmounted view: the old player stops without a listener left to say so.
    if (player?.exoPlayer?.isPlaying == true) {
      emit(KinescopeVideoEvent.EVENT_PLAYBACK_STATE, Arguments.createMap().apply { putBoolean("isPlaying", false) })
    }
    unhostPictureInPicture()
    exitFullscreen()
    dismissMenus(inlinePlayerView)
    inlinePlayerView.hideLiveStartDate()
    stopProgress()
    rotationListener.disable()
    castSession?.release()
    castSession = null
    detachPictureInPicture()
    player?.let { player ->
      player.exoPlayer?.removeListener(playerListener)
      player.unbindLifecycle()
      inlinePlayerView.setPlayer(null)
      player.release()
    }
    player = null
    video = null
    didEmitLoad = false
    isBuffering = false
    lastQuality = null
    naturalSize = VideoSize.UNKNOWN
    pendingTextTrack = false
    pendingAudioTrack = false
    didReportDrmUnsupported = false
    offlineQuality = null
    offlineTitle = null
    hiddenLivePosters.clear()
    didRenderFirstFrame = false
    keepsLivePoster = false
    updateKeepScreenOn()
  }

  // endregion

  // region Events

  private val playerListener = object : Player.Listener {
    override fun onPlaybackStateChanged(playbackState: Int) {
      when (playbackState) {
        Player.STATE_BUFFERING -> setBuffering(true)
        Player.STATE_READY -> {
          setBuffering(false)
          emitLoadIfNeeded()
          updateRotationListener()
        }
        Player.STATE_ENDED -> {
          setBuffering(false)
          stopProgress()
          emitProgress()
          emit(KinescopeVideoEvent.EVENT_END)
        }
        else -> Unit
      }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
      updateKeepScreenOn()
      emit(
        KinescopeVideoEvent.EVENT_PLAYBACK_STATE,
        Arguments.createMap().apply { putBoolean("isPlaying", isPlaying) },
      )
    }

    // `onProgress` goes on while the player wants to play, also while it buffers after a seek.
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
      if (playWhenReady) {
        restartProgress()
      } else {
        stopProgress()
        emitProgress()
      }
    }

    override fun onRenderedFirstFrame() {
      didRenderFirstFrame = true
      hiddenLivePosters.clear()
    }

    override fun onPlayerError(error: PlaybackException) {
      if (!didRenderFirstFrame) restoreLivePosters()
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
      val quality = KinescopeMappings.qualityName(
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
      // After the player view of the SDK handled the same change: it fills its track lists
      // there, and a selection made before that is lost.
      handler.post {
        applyTextTrack()
        applyAudioTrack()
      }
    }
  }

  private val isEmulator: Boolean
    get() = Build.FINGERPRINT.startsWith("generic") ||
      Build.FINGERPRINT.contains("emulator") ||
      Build.HARDWARE == "goldfish" ||
      Build.HARDWARE == "ranchu" ||
      Build.PRODUCT.startsWith("sdk_") ||
      Build.PRODUCT.contains("emulator")

  private fun emitLoadIfNeeded() {
    if (didEmitLoad) return
    val exoPlayer = player?.exoPlayer ?: return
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
      audioTrackNames().forEach { pushString(it) }
    }
    emit(
      KinescopeVideoEvent.EVENT_LOAD,
      Arguments.createMap().apply {
        putDouble("duration", durationSeconds(exoPlayer.duration))
        putDouble("currentTime", exoPlayer.currentPosition / 1000.0)
        putDouble("naturalWidth", naturalSize.width.toDouble())
        putDouble("naturalHeight", naturalSize.height.toDouble())
        putArray("qualities", qualities)
        putArray("subtitles", subtitles)
        putArray("audioTracks", audioTracks)
      },
    )
  }

  private fun emitProgress() {
    val exoPlayer = player?.exoPlayer ?: return
    emit(
      KinescopeVideoEvent.EVENT_PROGRESS,
      Arguments.createMap().apply {
        putDouble("currentTime", exoPlayer.currentPosition / 1000.0)
        putDouble("playableDuration", exoPlayer.bufferedPosition / 1000.0)
        putDouble("seekableDuration", durationSeconds(exoPlayer.duration))
      },
    )
  }

  private fun restartProgress() {
    stopProgress()
    handler.post(progressRunnable)
  }

  private fun stopProgress() {
    handler.removeCallbacks(progressRunnable)
  }

  private fun setBuffering(buffering: Boolean) {
    if (isBuffering == buffering) return
    isBuffering = buffering
    emit(KinescopeVideoEvent.EVENT_BUFFER, Arguments.createMap().apply { putBoolean("isBuffering", buffering) })
  }

  private fun emitError(message: String, code: String) {
    emit(
      KinescopeVideoEvent.EVENT_ERROR,
      Arguments.createMap().apply {
        putString("message", message)
        putString("code", code)
      },
    )
  }

  private fun durationSeconds(durationMs: Long): Double =
    if (durationMs == C.TIME_UNSET || durationMs < 0) 0.0 else durationMs / 1000.0

  private fun emit(name: String, data: WritableMap = Arguments.createMap()) {
    val dispatcher = UIManagerHelper.getEventDispatcher(reactContext) ?: return
    val surfaceId = UIManagerHelper.getSurfaceId(reactContext)
    dispatcher.dispatchEvent(KinescopeVideoEvent(surfaceId, id, name, data))
  }

  // endregion

  private companion object {
    /** `KinescopePlayerOptions.accentColor` default of the SDK. */
    const val DEFAULT_ACCENT_COLOR = "#6161FC"
    /** Time the screen takes to turn back after fullscreen. */
    const val ORIENTATION_SETTLE_MS = 400L
    const val CHROME_SETTLE_MS = 150L
  }
}
