import Foundation
import KinescopeSDK

/// Logic of the `KinescopeModule` TurboModule: SDK configuration, analytics and offline downloads.
@objc(KinescopeModuleImpl)
public final class KinescopeModuleImpl: NSObject {

  @objc public static let shared = KinescopeModuleImpl()

  @objc public var onDownloadChange: (([String: Any]) -> Void)?
  @objc public var onAnalyticsEvent: (([String: Any]) -> Void)?

  @objc public static var sdkVersion: String { Kinescope.sdkVersion }
  @objc public static var userAgent: String { KinescopeSDKConfigurator.userAgent }

  private var analyticsEnabled = false
  private lazy var downloads = KinescopeDownloadsController { [weak self] payload in
    self?.onDownloadChange?(payload)
  }

  private override init() {
    super.init()
  }

  /// Called when the module is created: the downloader restores the downloads of the previous launch.
  @objc public func start() {
    KinescopeSDKConfigurator.ensureConfigured()
    Kinescope.shared.setAnalytics(delegate: AnalyticsForwarder(module: self))
    downloads.attach()
  }

  // MARK: Configuration

  @objc public func configure(referer: String, endpoint: String) {
    KinescopeSDKConfigurator.configure(referer: referer, endpoint: endpoint)
    downloads.attach()
  }

  @objc public func setLoggingEnabled(_ enabled: Bool) {
    Kinescope.shared.set(logger: KinescopeDefaultLogger(),
                         levels: enabled ? KinescopeLoggerLevel.allCases : [])
  }

  @objc public func setAnalyticsEnabled(_ enabled: Bool) {
    analyticsEnabled = enabled
  }

  fileprivate func forwardAnalytics(event: String, data: String) {
    guard analyticsEnabled else {
      return
    }
    DispatchQueue.main.async { [weak self] in
      self?.onAnalyticsEvent?(["event": event, "data": data])
    }
  }

  // MARK: Downloads

  @objc public func getDownloadQualities(videoId: String,
                                         drmAuthToken: String,
                                         resolve: @escaping (Any?) -> Void,
                                         reject: @escaping (String, String, Error?) -> Void) {
    downloads.qualities(videoId: videoId, drmAuthToken: drmAuthToken, resolve: resolve, reject: reject)
  }

  @objc public func startDownload(videoId: String,
                                  height: Double,
                                  drmAuthToken: String,
                                  resolve: @escaping (Any?) -> Void,
                                  reject: @escaping (String, String, Error?) -> Void) {
    downloads.start(videoId: videoId, height: Int(height), drmAuthToken: drmAuthToken, resolve: resolve, reject: reject)
  }

  @objc public func pauseDownload(videoId: String) {
    downloads.pause(videoId: videoId)
  }

  @objc public func resumeDownload(videoId: String) {
    downloads.resume(videoId: videoId)
  }

  @objc public func removeDownload(videoId: String) -> Bool {
    downloads.remove(videoId: videoId)
  }

  @objc public func removeAllDownloads() {
    downloads.removeAll()
  }

  @objc public func getDownloads() -> [[String: Any]] {
    downloads.list()
  }

  /// File of a downloaded video for `KinescopePlayerConfig.localPlaybackURL`.
  static func localPlaybackURL(for videoId: String) -> URL? {
    KinescopeSDKConfigurator.ensureConfigured()
    return Kinescope.shared.videoDownloader?.getLocation(by: videoId)
  }
}

/// The SDK keeps the analytics delegate strongly, so it gets a small forwarder.
private final class AnalyticsForwarder: KinescopeAnalyticsDelegate {
  weak var module: KinescopeModuleImpl?

  init(module: KinescopeModuleImpl) {
    self.module = module
  }

  func didSendAnalytics(event: String, with data: String) {
    module?.forwardAnalytics(event: event, data: data)
  }
}
