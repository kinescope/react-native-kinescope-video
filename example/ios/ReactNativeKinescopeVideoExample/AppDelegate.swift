import AVFoundation
import ReactNativeKinescopeVideo
import UIKit

@main
class AppDelegate: UIResponder, UIApplicationDelegate {
  func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
  ) -> Bool {
    // Picture in Picture, Now Playing and `playInBackground` need the playback category.
    try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    return true
  }

  /// The app stays portrait; a Kinescope player in fullscreen may turn to landscape.
  func application(
    _ application: UIApplication,
    supportedInterfaceOrientationsFor window: UIWindow?
  ) -> UIInterfaceOrientationMask {
    KinescopeVideoOrientation.supportedInterfaceOrientations(for: window, default: .portrait)
  }
}
