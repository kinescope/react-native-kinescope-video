package io.kinescope.reactnative

import android.app.Dialog
import android.content.pm.ActivityInfo
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.facebook.react.uimanager.ThemedReactContext
import io.kinescope.sdk.view.KinescopePlayerView

/**
 * Fullscreen of `<KinescopeVideo />`: a dialog over the whole screen with a player view of its
 * own, the orientation for it, and `fullscreenOnRotate`.
 */
internal class KinescopeFullscreen(
  private val context: ThemedReactContext,
  private val host: Host,
) {

  /** The component the dialog shows the video of. */
  interface Host {
    /** There is a player to show: fullscreen opens only then. */
    val hasPlayer: Boolean
    /** The video is taller than wide: fullscreen keeps the orientation, rotation does not open it. */
    val isPortraitContent: Boolean
    /** Moves playback from the inline view to [view], the player view of the dialog. */
    fun moveTo(view: KinescopePlayerView)
    /** Moves playback back from [view] to the inline view. */
    fun moveBack(view: KinescopePlayerView)
    /** Before each draw of the dialog. @return `true` to skip this frame. */
    fun beforeDraw(): Boolean
    fun onFullscreenChanged(isFullscreen: Boolean)
  }

  private var dialog: Dialog? = null
  private var orientationBeforeFullscreen: Int? = null
  private var openedByRotation = false

  /** The player view of the dialog, `null` when it is closed. */
  var playerView: KinescopePlayerView? = null
    private set

  /** The dialog is another window with its own draw pass. */
  private val beforeDraw = ViewTreeObserver.OnPreDrawListener { !host.beforeDraw() }

  fun enter() {
    if (dialog != null || !host.hasPlayer) return
    val activity = context.currentActivity ?: return
    if (activity.isFinishing) return

    val view = KinescopePlayerView(activity)
    val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    dialog.setContentView(
      view,
      ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
    )
    dialog.setOnCancelListener { exit() }
    dialog.show()
    dialog.window?.let { window ->
      WindowCompat.setDecorFitsSystemWindows(window, false)
      WindowInsetsControllerCompat(window, window.decorView).apply {
        hide(WindowInsetsCompat.Type.systemBars())
        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      }
    }

    this.dialog = dialog
    playerView = view
    host.moveTo(view)
    // Landscape videos turn to landscape. Portrait videos keep the current orientation.
    if (!host.isPortraitContent) {
      orientationBeforeFullscreen = activity.requestedOrientation
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    view.viewTreeObserver.addOnPreDrawListener(beforeDraw)
    host.onFullscreenChanged(true)
  }

  fun exit() {
    val dialog = dialog ?: return
    val view = playerView
    view?.viewTreeObserver?.removeOnPreDrawListener(beforeDraw)
    view?.keepScreenOn = false
    this.dialog = null
    playerView = null
    openedByRotation = false

    view?.let(host::moveBack)
    dialog.setOnCancelListener(null)
    dialog.dismiss()
    orientationBeforeFullscreen?.let { context.currentActivity?.requestedOrientation = it }
    orientationBeforeFullscreen = null
    host.onFullscreenChanged(false)
  }

  fun toggle() {
    if (dialog == null) enter() else exit()
  }

  /** `fullscreenOnRotate`: the device angle decides, the Activity orientation stays as the app set it. */
  fun followRotation(enabled: Boolean) {
    if (enabled && rotationListener.canDetectOrientation()) {
      rotationListener.enable()
    } else {
      rotationListener.disable()
    }
  }

  private val rotationListener by lazy {
    object : OrientationEventListener(context) {
      override fun onOrientationChanged(degrees: Int) {
        if (degrees == ORIENTATION_UNKNOWN || host.isPortraitContent || !host.hasPlayer) return
        val systemLocked = Settings.System.getInt(
          context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1,
        ) == 0
        if (systemLocked) return
        val landscape = degrees in 60..120 || degrees in 240..300
        val portrait = degrees <= 20 || degrees >= 340 || degrees in 160..200
        if (landscape && dialog == null) {
          enter()
          openedByRotation = dialog != null
        } else if (portrait && openedByRotation) {
          exit()
        }
      }
    }
  }
}
