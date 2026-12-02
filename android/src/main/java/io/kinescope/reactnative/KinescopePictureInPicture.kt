package io.kinescope.reactnative

import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import io.kinescope.sdk.player.KinescopePictureInPictureSession
import io.kinescope.sdk.player.KinescopeVideoPlayer
import io.kinescope.sdk.view.KinescopePlayerView

/**
 * Picture-in-Picture of `<KinescopeVideo />`: the session of the SDK, and the player view over the
 * whole Activity window for the PiP time.
 */
internal class KinescopePictureInPicture(private val host: Host) {

  /** The component the PiP window shows the video of. */
  interface Host {
    /** The player view that shows the video now: the session watches its layout. */
    val activePlayerView: KinescopePlayerView
    /** Player views besides the active one that get the PiP button. */
    val otherPlayerViews: List<KinescopePlayerView>
    /** Moves playback from the inline view to [view], the player view over the window. */
    fun moveTo(view: KinescopePlayerView)
    /** Moves playback back from [view] to the inline view. */
    fun moveBack(view: KinescopePlayerView)
    fun onPictureInPictureChanged(isActive: Boolean)
  }

  private var session: KinescopePictureInPictureSession? = null
  private var overlay: FrameLayout? = null
  /** This player asked for PiP: it moves to the overlay once the window is in PiP. */
  private var requested = false
  private val handler = Handler(Looper.getMainLooper())

  /** The player view over the whole window while in PiP, `null` otherwise. */
  var playerView: KinescopePlayerView? = null
    private set

  /** Starts the session for [player] if there is none. */
  fun attach(activity: AppCompatActivity, player: KinescopeVideoPlayer) {
    if (session != null) return
    val session = KinescopePictureInPictureSession(
      activity = activity,
      playerView = { host.activePlayerView },
      player = { player },
      additionalPlayerViews = { host.otherPlayerViews },
    )
    session.onEnteringPip = {
      requested = true
      host.onPictureInPictureChanged(true)
    }
    session.onExitingPip = {
      requested = false
      hideOverlay()
      host.onPictureInPictureChanged(false)
    }
    session.attach()
    this.session = session
    // The SDK waits for a layout of the inline view before it asks for PiP: the player
    // moves only once the window is in PiP.
    KinescopeVideoActivityHelper.register(session) { inPictureInPicture ->
      if (inPictureInPicture && requested) showOverlay(activity)
    }
  }

  /** Ends the session and moves playback back to the inline view. */
  fun detach() {
    hideOverlay()
    val session = session ?: return
    this.session = null
    requested = false
    KinescopeVideoActivityHelper.unregister(session)
    session.detach()
  }

  /**
   * In Picture-in-Picture the system shows the whole Activity window scaled down, laid out by
   * React Native as the app screen: the status bar margin, the views around the player. For the
   * PiP time the player moves to a black view over the whole window, like the fullscreen dialog.
   * Called before the SDK session hears of PiP, so it prepares this view for it.
   */
  private fun showOverlay(activity: AppCompatActivity) {
    if (playerView != null) return
    val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
    val view = KinescopePlayerView(activity)
    val overlay = FrameLayout(activity).apply {
      setBackgroundColor(android.graphics.Color.BLACK)
      // Touches must not reach the React views under it while the PiP window opens.
      isClickable = true
      addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }
    content.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    this.overlay = overlay
    playerView = view
    host.moveTo(view)
  }

  private fun hideOverlay() {
    val view = playerView ?: return
    val overlay = overlay
    playerView = null
    this.overlay = null
    host.moveBack(view)
    // The SDK looks for a closed PiP window in a post on this view: the view goes after it.
    handler.post { (overlay?.parent as? ViewGroup)?.removeView(overlay) }
  }
}
