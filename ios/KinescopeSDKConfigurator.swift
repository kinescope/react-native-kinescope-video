import Foundation
import KinescopeSDK
import UIKit

/// `KinescopeConfig` is global in the iOS SDK and has to be set before the first player
/// and before the downloaders are used. It combines `Kinescope.configure` from JS with
/// the `referer` of the player being created.
enum KinescopeSDKConfigurator {

  static let defaultEndpoint = "https://kinescope.io/"
  static let defaultReferer = "https://kinescope.io/"

  private(set) static var endpoint: String?
  private(set) static var referer: String?
  /// The SDK picks the DRM by `User-Agent`: it names the bridge, its version and the platform.
  static let userAgent = makeUserAgent(version: KinescopeReactNativeVersion.version,
                                       osVersion: UIDevice.current.systemVersion,
                                       sdkVersion: Kinescope.sdkVersion)

  private static var applied: [String?]?
  /// `referer` of the last player that set one. The SDK has one global config, so `configure`
  /// must not take it away from a playing video.
  private static var playerReferer: String?

  static func configure(referer: String?, endpoint: String?) {
    self.referer = referer.nonEmpty
    self.endpoint = endpoint.nonEmpty.map(normalizedEndpoint)
    apply(referer: playerReferer)
  }

  /// `KinescopeReactNative/2.0.0 (iOS 26.6; ios-kinescope-player 1.0.6)`.
  static func makeUserAgent(version: String, osVersion: String, sdkVersion: String) -> String {
    "KinescopeReactNative/\(version) (iOS \(osVersion); ios-kinescope-player \(sdkVersion))"
  }

  /// `https://` and a trailing `/` for a host such as `video.example.com`.
  static func normalizedEndpoint(_ value: String) -> String {
    var endpoint = value.contains("://") ? value : "https://\(value)"
    if !endpoint.hasSuffix("/") {
      endpoint += "/"
    }
    return endpoint
  }

  /// Sets the SDK config. A player passes its own `referer`, `nil` uses the global one.
  static func apply(referer override: String?) {
    playerReferer = override.nonEmpty
    let referer = override.nonEmpty ?? self.referer ?? defaultReferer
    let values = [endpoint, referer]
    guard applied != values else {
      return
    }
    applied = values
    Kinescope.shared.setConfig(KinescopeConfig(endpoint: endpoint ?? defaultEndpoint,
                                               referer: referer,
                                               userAgent: userAgent))
  }

  /// The SDK services exist only after the first `setConfig`.
  static func ensureConfigured() {
    if applied == nil {
      apply(referer: nil)
    }
  }
}

private extension Optional where Wrapped == String {
  var nonEmpty: String? {
    guard let value = self?.trimmingCharacters(in: .whitespacesAndNewlines), !value.isEmpty else {
      return nil
    }
    return value
  }
}
