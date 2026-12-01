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

  private val sessions = mutableListOf<WeakReference<KinescopePictureInPictureSession>>()

  internal fun register(session: KinescopePictureInPictureSession) {
    sessions.removeAll { it.get() == null || it.get() === session }
    sessions.add(WeakReference(session))
  }

  internal fun unregister(session: KinescopePictureInPictureSession) {
    sessions.removeAll { it.get() == null || it.get() === session }
  }

  @JvmStatic
  fun onStop() {
    sessions.mapNotNull { it.get() }.forEach { it.onStop() }
  }

  @JvmStatic
  fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    sessions.mapNotNull { it.get() }.forEach {
      it.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    }
  }
}
