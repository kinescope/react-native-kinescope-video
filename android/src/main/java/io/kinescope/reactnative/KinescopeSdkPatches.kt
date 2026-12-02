package io.kinescope.reactnative

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.core.view.isVisible
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.kinescope.sdk.chapters.KinescopeChaptersView
import io.kinescope.sdk.player.KinescopeVideoPlayer
import io.kinescope.sdk.utils.LiveInformerFormatter
import io.kinescope.sdk.view.KinescopeCaptionsSearchView
import io.kinescope.sdk.view.KinescopePlayerView

/**
 * What the bridge does around gaps of kotlin-kinescope-player 0.1.23, in one place: the player
 * view reads as the bridge, and this file is the list of what the SDK should do itself. Each part
 * names the SDK behaviour it works around; remove it once the SDK does that.
 *
 * Some parts reach into the views of the SDK by resource id, which only this file does.
 * One instance per component; [attach] each new player.
 */
@OptIn(markerClass = [UnstableApi::class])
internal class KinescopeSdkPatches(private val context: Context) {

  private var player: KinescopeVideoPlayer? = null

  /** Title of a downloaded video: the SDK shows the title of its own metadata only. */
  private var offlineTitle: String? = null
  /** Posters hidden before the first frame of a broadcast, shown again if it fails. */
  private val hiddenLivePosters = mutableListOf<View>()
  private var didRenderFirstFrame = false
  private var keepsLivePoster = false

  private val playerListener = object : Player.Listener {
    override fun onRenderedFirstFrame() {
      didRenderFirstFrame = true
      hiddenLivePosters.clear()
    }

    /** A broadcast failed before its first frame: the posters hidden for it come back. */
    override fun onPlayerError(error: PlaybackException) {
      if (didRenderFirstFrame) return
      keepsLivePoster = true
      hiddenLivePosters.forEach { it.visibility = View.VISIBLE }
      hiddenLivePosters.clear()
    }
  }

  /** The player the parts work with, or `null` when it is released. */
  fun attach(player: KinescopeVideoPlayer?) {
    this.player?.exoPlayer?.removeListener(playerListener)
    this.player = player
    player?.exoPlayer?.addListener(playerListener)
    offlineTitle = null
    hiddenLivePosters.clear()
    didRenderFirstFrame = false
    keepsLivePoster = false
  }

  /** What a player view needs from these parts: a new view, or a view after `applyTemplateOptions()`. */
  fun prepare(view: KinescopePlayerView, props: KinescopeVideoProps) {
    showLiveAwaitingCover(view)
    applyOfflineTitle(view, props)
  }

  /**
   * Before each draw of the views, and after a change of the props.
   * @return `true` when the chrome changed: the frame is skipped and drawn again with it.
   */
  fun beforeDraw(
    views: List<KinescopePlayerView>,
    isFullscreen: (KinescopePlayerView) -> Boolean,
    props: KinescopeVideoProps,
  ): Boolean {
    var redraw = enforceChromeFlags(views, isFullscreen, props)
    views.forEach {
      if (hideLivePosterBeforeFirstFrame(it)) redraw = true
      if (hideStaleLiveBadge(it)) redraw = true
    }
    return redraw
  }

  /**
   * SDK: `applyTemplateOptions()` and `refreshPlayerChrome()` reset the `show*` flags from
   * `controls` (`syncLegacyChromeFlags`), and the SDK calls them itself too. The flags of the
   * props are put back, and the chrome is laid out again with `setIsFullscreen`, which keeps the
   * view's own state and does not reset them.
   * @return `true` when a flag changed.
   */
  private fun enforceChromeFlags(
    views: List<KinescopePlayerView>,
    isFullscreen: (KinescopePlayerView) -> Boolean,
    props: KinescopeVideoProps,
  ): Boolean {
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
    views.forEach { it.setIsFullscreen(isFullscreen(it)) }
    return true
  }

  /** SDK: the title line shows the metadata of the SDK, which a downloaded video does not have. */
  fun setOfflineTitle(title: String, views: List<KinescopePlayerView>, props: KinescopeVideoProps) {
    offlineTitle = title
    views.forEach { applyOfflineTitle(it, props) }
  }

  private fun applyOfflineTitle(view: KinescopePlayerView, props: KinescopeVideoProps) {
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

  /**
   * SDK: the awaiting cover and the start date line exist, but only its demo app shows them.
   * Shown here for a broadcast that has not started; the cover is a no-op with
   * `showLiveAwaitingCover={false}`.
   */
  private fun showLiveAwaitingCover(view: KinescopePlayerView) {
    val video = player?.getVideo() ?: return
    val startsAt = video.live?.startsAt
    if (video.isLive && isLiveNotStarted(startsAt)) {
      view.showLiveAwaitingCover()
      startsAt?.let { view.showLiveStartDate(it) }
    }
  }

  /**
   * SDK: a broadcast on air that starts by itself shows the default poster, then the video poster
   * with the live badge, then the first frame. The poster stays hidden until the first frame
   * instead, like in the web player.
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
    if (!video.isLive || !exoPlayer.playWhenReady || isLiveNotStarted(video.live?.startsAt)) return false
    poster.visibility = View.GONE
    hiddenLivePosters.add(poster)
    return true
  }

  /** SDK: the Live badge is shown for a broadcast and never hidden, also for a video after it. */
  private fun hideStaleLiveBadge(view: KinescopePlayerView): Boolean {
    val video = player?.getVideo() ?: return false
    // A live event can come as another `type` with a `live` block: its badge stays.
    if (video.isLive || video.live != null) return false
    val badge = view.findViewById<View>(io.kinescope.sdk.R.id.live_data_ll) ?: return false
    if (badge.visibility != View.VISIBLE) return false
    badge.visibility = View.GONE
    return true
  }

  /**
   * SDK: the menus and the live start date belong to the view, which outlives the player: an open
   * subtitles, chapters or playlist menu would stay with the items of the previous video.
   */
  fun clearForNextVideo(view: KinescopePlayerView) {
    view.settingsMenu?.dismiss()
    view.dismissPlaylistMenu()
    view.findViewById<KinescopeChaptersView>(io.kinescope.sdk.R.id.chapters_menu)?.dismiss()
    view.findViewById<KinescopeCaptionsSearchView>(io.kinescope.sdk.R.id.captions_search_overlay)?.let { search ->
      if (search.hasFocus()) {
        context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
      }
      search.dismiss()
    }
    view.hideLiveStartDate()
  }

  /** SDK: the PiP session sets the button of the views it sees on attach; later ones get it here. */
  fun sharePictureInPictureButton(views: List<KinescopePlayerView>) {
    val callback = views.firstNotNullOfOrNull { it.onPictureInPictureButtonCallback } ?: return
    views.forEach { it.onPictureInPictureButtonCallback = callback }
  }
}

/** A live broadcast whose scheduled start (`live.starts_at`) is still ahead. */
internal fun isLiveNotStarted(startsAt: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
  val start = startsAt?.takeIf { it.isNotBlank() }
    ?.let { LiveInformerFormatter.parseLiveStartDateMillis(it) }
    ?: return false
  return start > nowMs
}
