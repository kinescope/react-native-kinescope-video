package io.kinescope.reactnative

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.util.UnstableApi
import com.facebook.react.bridge.Arguments
import com.facebook.react.uimanager.ThemedReactContext
import io.kinescope.reactnative.downloads.KinescopeDownloads
import io.kinescope.sdk.models.videos.KinescopeVideo
import io.kinescope.sdk.player.KinescopeCastSession
import io.kinescope.sdk.player.KinescopeDrmNotSupportedException
import io.kinescope.sdk.player.KinescopeVideoPlayer
import io.kinescope.sdk.playlist.KinescopePlaylistItem
import io.kinescope.sdk.view.KinescopePlayerView

/**
 * The native player behind `<KinescopeVideo />`: a [KinescopePlayerView] driven by a [KinescopeVideoPlayer].
 *
 * The parts: [KinescopeVideoProps] (props → player options), [KinescopePlayerEvents] (player →
 * events), [KinescopeTrackSelection], [KinescopeFullscreen], [KinescopePictureInPicture] and
 * [KinescopeSdkPatches]. This class owns the player and the inline view, applies the props and
 * moves playback between the player views.
 */
@OptIn(markerClass = [UnstableApi::class])
class KinescopeVideoView(private val reactContext: ThemedReactContext) : FrameLayout(reactContext) {

  internal val props = KinescopeVideoProps()
  /** Props already pushed to the player, to apply only what changed. */
  private var applied: KinescopeVideoProps? = null

  private val inlinePlayerView = KinescopePlayerView(reactContext)
  private var player: KinescopeVideoPlayer? = null
  private var video: KinescopeVideo? = null
  private var castSession: KinescopeCastSession? = null
  /** Quality of a downloaded video: the SDK has no metadata to label it. */
  private var offlineQuality: Pair<Int, String>? = null

  private val patches = KinescopeSdkPatches(reactContext)
  private val tracks = KinescopeTrackSelection()

  private val events = KinescopePlayerEvents(
    reactContext,
    this,
    object : KinescopePlayerEvents.Listener {
      override val progressIntervalMs get() = props.progressUpdateInterval.toLong()
      override fun onReady() = updateRotation()
      override fun onIsPlayingChanged() = updateKeepScreenOn()
      override fun onTracksChanged() = applyTracks()
    },
  )

  private val fullscreen = KinescopeFullscreen(
    reactContext,
    object : KinescopeFullscreen.Host {
      override val hasPlayer get() = player != null
      override val isPortraitContent get() = events.naturalSize.let { it.width in 1 until it.height }
      override fun moveTo(view: KinescopePlayerView) {
        player?.let { attach(view, it) }
      }
      override fun moveBack(view: KinescopePlayerView) {
        player?.let { KinescopePlayerView.switchTargetView(view, inlinePlayerView, it) }
        inlinePlayerView.setIsFullscreen(false)
      }
      override fun beforeDraw() = fixChromeBeforeDraw()
      override fun onFullscreenChanged(isFullscreen: Boolean) {
        updateKeepScreenOn()
        if (!isFullscreen) {
          // The screen turns back after the dialog closes: lay the inline chrome out for the final size.
          post(measureAndLayout)
          postDelayed(measureAndLayout, ORIENTATION_SETTLE_MS)
          scheduleChromeSettle()
        }
        events.emit(KinescopeVideoEvent.EVENT_FULLSCREEN, Arguments.createMap().apply { putBoolean("isFullscreen", isFullscreen) })
      }
    },
  )

  private val pictureInPicture = KinescopePictureInPicture(
    object : KinescopePictureInPicture.Host {
      override val activePlayerView get() = this@KinescopeVideoView.activePlayerView
      override val otherPlayerViews get() = listOfNotNull(fullscreen.playerView)
      override fun moveTo(view: KinescopePlayerView) {
        // The dialog is a window of its own: PiP shows the Activity window.
        fullscreen.exit()
        player?.let { attach(view, it) }
      }
      override fun moveBack(view: KinescopePlayerView) {
        player?.let { KinescopePlayerView.switchTargetView(view, inlinePlayerView, it) }
      }
      override fun onPictureInPictureChanged(isActive: Boolean) {
        events.emit(KinescopeVideoEvent.EVENT_PICTURE_IN_PICTURE, Arguments.createMap().apply { putBoolean("isActive", isActive) })
      }
    },
  )

  private val activePlayerView: KinescopePlayerView
    get() = pictureInPicture.playerView ?: fullscreen.playerView ?: inlinePlayerView

  private val allPlayerViews: List<KinescopePlayerView>
    get() = listOfNotNull(inlinePlayerView, fullscreen.playerView, pictureInPicture.playerView)

  private fun isFullscreenView(view: KinescopePlayerView) = view === fullscreen.playerView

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

  private val layoutBeforeDraw = ViewTreeObserver.OnPreDrawListener {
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

  /** @return `true` when the chrome changed and the frame has to be drawn again. */
  private fun fixChromeBeforeDraw(): Boolean =
    patches.beforeDraw(allPlayerViews, ::isFullscreenView, props)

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
    if (fullscreen.playerView == null) {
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

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    viewTreeObserver.addOnPreDrawListener(layoutBeforeDraw)
    updateRotation()
  }

  override fun onDetachedFromWindow() {
    viewTreeObserver.removeOnPreDrawListener(layoutBeforeDraw)
    removeCallbacks(settleChrome)
    fullscreen.followRotation(false)
    super.onDetachedFromWindow()
  }

  // endregion

  // region Player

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

    val player = KinescopeVideoPlayer(reactContext, props.playerOptions())
    this.player = player
    events.attach(player.exoPlayer)
    patches.attach(player)
    inlinePlayerView.setPlayer(player)
    applyViewState(inlinePlayerView)
    applyVolume()
    applyRate()
    player.exoPlayer?.limitVideoHeight(props.maxVideoHeight)
    attachSessions()
    updateKeepScreenOn()

    events.emit(KinescopeVideoEvent.EVENT_LOAD_START)

    if (props.offline) {
      playOffline(player)
      return
    }

    player.loadVideo(
      props.videoId,
      onSuccess = { loaded ->
        if (this.player !== player) return@loadVideo
        video = loaded
        events.video = loaded
        allPlayerViews.forEach(::applyViewState)
        applyVolume()
        applyRate()
        tracks.request()
        applyTracks()
      },
      onFailed = { error ->
        if (this.player !== player) return@loadVideo
        val code = if (error is KinescopeDrmNotSupportedException) "DRM_NOT_SUPPORTED" else "LOAD_FAILED"
        events.emitError(error?.message ?: "Video failed to load", code)
      },
    )
  }

  /** A downloaded video: the source and its labels come from [KinescopeDownloads]. */
  private fun playOffline(player: KinescopeVideoPlayer) {
    val offline = KinescopeDownloads.offlinePlayback(reactContext, props.videoId)
    val exoPlayer = player.exoPlayer
    if (offline == null || exoPlayer == null) {
      events.emitError("The video is not downloaded", "NOT_DOWNLOADED")
      return
    }
    if (offline.height > 0) {
      offlineQuality = offline.height to offline.qualityName
      player.setQualityNamesByHeight(mapOf(offline.height to offline.qualityName))
      allPlayerViews.forEach(::applyOfflineQuality)
    }
    patches.setOfflineTitle(offline.title, allPlayerViews, props)
    offline.posterUrl.takeIf { it.isNotEmpty() }?.let { inlinePlayerView.showPoster(it) }
    exoPlayer.setMediaSource(offline.mediaSource)
    player.applyPlaybackOptions()
    applyVolume()
    // The `textTrack` and `audioTrack` props apply once the downloaded tracks are known.
    tracks.request()
    exoPlayer.playWhenReady = !props.paused
    exoPlayer.prepare()
  }

  /** Stops playback and drops the player. Called when React removes the view. */
  fun destroy() {
    releasePlayer()
    applied = null
  }

  private fun releasePlayer() {
    events.attach(null)
    pictureInPicture.detach()
    fullscreen.exit()
    patches.clearForNextVideo(inlinePlayerView)
    fullscreen.followRotation(false)
    castSession?.release()
    castSession = null
    player?.let { player ->
      player.unbindLifecycle()
      inlinePlayerView.setPlayer(null)
      player.release()
    }
    player = null
    video = null
    tracks.clear()
    offlineQuality = null
    patches.attach(null)
    updateKeepScreenOn()
  }

  // endregion

  // region Props

  private fun applyRuntimeProps(previous: KinescopeVideoProps) {
    val player = player ?: return
    val options = player.kinescopePlayerOptions

    props.applyPlaybackOptions(options)

    var refreshTemplate = false
    if (previous.repeat != props.repeat) {
      options.loop = props.repeat
      refreshTemplate = true
    }
    if (props.chromeDiffers(previous)) {
      props.applyChromeOptions(options)
      refreshTemplate = true
    }
    if (previous.quality != props.quality) {
      options.quality = qualityOption(props.quality)
      refreshTemplate = true
    }
    if (refreshTemplate) {
      allPlayerViews.forEach(::applyViewState)
      applyVolume()
    }
    if (previous.cast != props.cast || previous.pictureInPicture != props.pictureInPicture) {
      attachSessions()
    }
    if (previous.playlist != props.playlist ||
      previous.playlistItemId != props.playlistItemId ||
      previous.customButtons != props.customButtons
    ) {
      allPlayerViews.forEach(::applyPlayerViewProps)
    }
    if (previous.muted != props.muted || previous.volume != props.volume) {
      options.muted = props.muted
      applyVolume()
    }
    if (previous.rate != props.rate) {
      applyRate()
    }
    if (previous.maxVideoHeight != props.maxVideoHeight) {
      player.exoPlayer?.limitVideoHeight(props.maxVideoHeight)
    }
    val textChanged = previous.textTrack != props.textTrack
    val audioChanged = previous.audioTrack != props.audioTrack
    if (textChanged || audioChanged) {
      tracks.request(text = textChanged, audio = audioChanged)
      applyTracks()
    }
    if (previous.playInBackground != props.playInBackground) {
      options.backgroundPlaybackAllowed = props.playInBackground
      bindLifecycle()
    }
    if (previous.fullscreenOnRotate != props.fullscreenOnRotate) {
      updateRotation()
    }
    if (previous.keepScreenOn != props.keepScreenOn) {
      updateKeepScreenOn()
    }
    // A change of the chrome props shows without waiting for a draw.
    fixChromeBeforeDraw()
    if (previous.paused != props.paused) {
      if (props.paused) player.pause() else player.play()
    }
    if (previous.progressUpdateInterval != props.progressUpdateInterval) {
      events.restartProgress()
    }

    applied = props.copy()
  }

  private fun applyVolume() {
    val muted = props.muted || props.background
    player?.exoPlayer?.volume = if (muted) 0f else props.volume.coerceIn(0f, 1f)
  }

  private fun applyRate() {
    if (props.rate > 0f) {
      player?.setPlaybackSpeed(props.rate)
    }
  }

  private fun applyTracks() {
    val exoPlayer = player?.exoPlayer ?: return
    tracks.apply(exoPlayer, video, props, activePlayerView)
  }

  /** The screen stays on while the video plays, and all the time with `keepScreenOn`. */
  private fun updateKeepScreenOn() {
    val on = props.keepScreenOn || player?.exoPlayer?.isPlaying == true
    keepScreenOn = on
    fullscreen.playerView?.keepScreenOn = on
  }

  private fun updateRotation() {
    fullscreen.followRotation(props.fullscreenOnRotate && player != null)
  }

  // endregion

  // region Player views

  /** Callbacks of a player view: the inline one and the fullscreen one get the same. */
  private fun configurePlayerView(view: KinescopePlayerView) {
    view.onFullscreenButtonCallback = { fullscreen.toggle() }
    view.onPlaylistItemSelected = { item ->
      events.emit(KinescopeVideoEvent.EVENT_PLAYLIST_ITEM_SELECT, Arguments.createMap().apply { putString("id", item.id) })
    }
    view.onAttachmentSelected = { attachment ->
      events.emit(
        KinescopeVideoEvent.EVENT_ATTACHMENT_PRESS,
        Arguments.createMap().apply {
          putString("id", attachment.id)
          putString("title", attachment.title)
          putString("url", attachment.url)
          putString("filename", attachment.filename)
        },
      )
    }
    view.onPlaybackStallListener = { message -> events.emitError(message, "PLAYBACK_STALLED") }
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

  /**
   * Everything a player view keeps itself, beyond the player: the chrome options, the parts of
   * [KinescopeSdkPatches], the offline quality, the playlist and the custom buttons. A new view
   * gets it in [attach]; a change of these props gives it to every view.
   */
  private fun applyViewState(view: KinescopePlayerView) {
    view.applyTemplateOptions()
    patches.prepare(view, props)
    applyOfflineQuality(view)
    applyPlayerViewProps(view)
  }

  /**
   * Moves playback from the inline view to a new view: the fullscreen dialog or the PiP overlay.
   * The new view starts from the SDK defaults, so it gets the whole state of [applyViewState].
   */
  private fun attach(view: KinescopePlayerView, player: KinescopeVideoPlayer) {
    configurePlayerView(view)
    KinescopePlayerView.switchTargetView(inlinePlayerView, view, player)
    view.setIsFullscreen(isFullscreenView(view))
    patches.sharePictureInPictureButton(allPlayerViews)
    applyViewState(view)
    applyVolume()
  }

  private fun applyOfflineQuality(view: KinescopePlayerView) {
    val (height, name) = offlineQuality ?: return
    view.setQualityNamesByHeight(mapOf(height to name))
    view.setVideoQualityVariant(height)
  }

  /** Playlist and custom buttons, which the player views keep themselves. */
  private fun applyPlayerViewProps(view: KinescopePlayerView) {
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
    view.setPlaylistItems(items, props.playlistItemId.ifEmpty { null })
    view.configureChrome {
      clearButtons()
      buttons.forEach { (id, icon) ->
        addButton(id, icon) {
          events.emit(KinescopeVideoEvent.EVENT_CUSTOM_BUTTON_PRESS, Arguments.createMap().apply { putString("id", id) })
        }
      }
    }
  }

  // endregion

  // region Activity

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
          additionalPlayerViews = { listOfNotNull(fullscreen.playerView) },
        ).also { it.attach() }
      } catch (_: Exception) {
        null // Google Play services or the Cast framework are not available.
      }
    } else if (!props.cast) {
      castSession?.release()
      castSession = null
    }

    if (props.wantsPictureInPicture && activity != null && player != null) {
      pictureInPicture.attach(activity, player)
      patches.sharePictureInPictureButton(allPlayerViews)
    } else if (!props.wantsPictureInPicture) {
      pictureInPicture.detach()
    }
    bindLifecycle()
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

  fun enterFullscreen() = fullscreen.enter()

  fun exitFullscreen() = fullscreen.exit()

  // endregion

  private companion object {
    /** Time the screen takes to turn back after fullscreen. */
    const val ORIENTATION_SETTLE_MS = 400L
    const val CHROME_SETTLE_MS = 150L
  }
}
