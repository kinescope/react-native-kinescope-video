package io.kinescope.reactnative

import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import io.kinescope.sdk.player.KinescopePictureInPictureSession
import java.lang.ref.WeakReference

/**
 * Picture-in-Picture on Android needs callbacks of the host Activity. Forward them from
 * `MainActivity` and turn PiP on:
 *
 * ```kotlin
 * override fun onCreate(savedInstanceState: Bundle?) {
 *   super.onCreate(savedInstanceState)
 *   KinescopeVideoActivityHelper.pictureInPictureEnabled = true
 * }
 *
 * override fun onStop() {
 *   KinescopeVideoActivityHelper.onStop()
 *   super.onStop()
 * }
 *
 * override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
 *   super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
 *   KinescopeVideoActivityHelper.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
 * }
 * ```
 *
 * The Activity also needs `android:supportsPictureInPicture="true"`.
 */
@OptIn(markerClass = [UnstableApi::class])
object KinescopeVideoActivityHelper {

  /** Shows the PiP button of players with `pictureInPicture`. Set it once the Activity forwards its callbacks. */
  @JvmStatic
  var pictureInPictureEnabled: Boolean = false

  private class Registration(
    val session: WeakReference<KinescopePictureInPictureSession>,
    /** Called before the session hears of the change. */
    val onModeChanged: (Boolean) -> Unit,
  )

  private val registrations = mutableListOf<Registration>()

  internal fun register(session: KinescopePictureInPictureSession, onModeChanged: (Boolean) -> Unit) {
    registrations.removeAll { it.session.get() == null || it.session.get() === session }
    registrations.add(Registration(WeakReference(session), onModeChanged))
  }

  internal fun unregister(session: KinescopePictureInPictureSession) {
    registrations.removeAll { it.session.get() == null || it.session.get() === session }
  }

  @JvmStatic
  fun onStop() {
    registrations.mapNotNull { it.session.get() }.forEach { it.onStop() }
  }

  @JvmStatic
  fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    registrations.toList().forEach { registration ->
      val session = registration.session.get() ?: return@forEach
      registration.onModeChanged(isInPictureInPictureMode)
      session.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    }
  }
}
