import KinescopeSDK
import UIKit

/// Lets a portrait app show landscape videos in fullscreen.
///
/// The fullscreen screen of the SDK supports only landscape for a landscape video. In an app
/// that allows only portrait, UIKit finds no common orientation and terminates the app.
/// Return this from the app delegate: the app keeps `defaultMask`, and landscape is added
/// while a Kinescope fullscreen player is on screen.
///
/// ```swift
/// import ReactNativeKinescopeVideo
///
/// func application(_ application: UIApplication,
///                  supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
///   KinescopeVideoOrientation.supportedInterfaceOrientations(for: window, default: .portrait)
/// }
/// ```
@objc(KinescopeVideoOrientation)
public final class KinescopeVideoOrientation: NSObject {

  /// `true` once the app delegate asked for the orientations through this class.
  @objc public private(set) static var isInstalled = false

  @objc public static func supportedInterfaceOrientations(
    for window: UIWindow?,
    default defaultMask: UIInterfaceOrientationMask
  ) -> UIInterfaceOrientationMask {
    isInstalled = true
    guard isFullscreenPresented(in: window) else {
      return defaultMask
    }
    return defaultMask.union(.allButUpsideDown)
  }

  /// Whether the SDK can open fullscreen for a landscape video without terminating the app.
  static func canPresentLandscape(in window: UIWindow?) -> Bool {
    if isInstalled {
      return true
    }
    let mask = UIApplication.shared.supportedInterfaceOrientations(for: window ?? keyWindow)
    // The call above reaches the app delegate, which may be this class.
    return isInstalled || !mask.intersection(.landscape).isEmpty
  }

  private static var keyWindow: UIWindow? {
    UIApplication.shared.connectedScenes
      .compactMap { $0 as? UIWindowScene }
      .flatMap(\.windows)
      .first { $0.isKeyWindow }
  }

  private static func isFullscreenPresented(in window: UIWindow?) -> Bool {
    let windows = window.map { [$0] } ?? UIApplication.shared.connectedScenes
      .compactMap { $0 as? UIWindowScene }
      .flatMap(\.windows)
    for window in windows {
      var controller = window.rootViewController
      while let current = controller {
        if current is KinescopeFullscreenViewController {
          return true
        }
        controller = current.presentedViewController
      }
    }
    return false
  }
}
