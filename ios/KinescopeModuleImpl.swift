import Foundation
import KinescopeSDK
import UIKit

// MARK: - SDK configuration

/// `KinescopeConfig` is global in the iOS SDK and has to be set before the first player
/// and before the downloaders are used. It combines `Kinescope.configure` from JS with
/// the `referer` of the player being created.
enum KinescopeSDKConfigurator {

  static let defaultEndpoint = "https://kinescope.io/"
  static let defaultReferer = "https://kinescope.io/"

  private(set) static var endpoint: String?
  private(set) static var referer: String?
  /// The SDK picks the DRM by `User-Agent`: it names the bridge, its version and the platform.
  static let userAgent = KinescopeMappings.userAgent(version: KinescopeReactNativeVersion.version,
                                                     osVersion: UIDevice.current.systemVersion,
                                                     sdkVersion: Kinescope.sdkVersion)

  private static var applied: [String?]?
  /// `referer` of the last player that set one. The SDK has one global config, so `configure`
  /// must not take it away from a playing video.
  private static var playerReferer: String?

  static func configure(referer: String?, endpoint: String?) {
    self.referer = referer.nonEmpty
    self.endpoint = endpoint.nonEmpty.map(KinescopeMappings.normalizedEndpoint)
    apply(referer: playerReferer)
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

// MARK: - Module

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

// MARK: - Downloads

/// Offline HLS downloads with FairPlay keys through `Kinescope.shared.videoDownloader`.
///
/// The SDK lists only finished downloads and keeps the metadata privately, so the state of
/// each download (title, poster, progress) is kept here in `UserDefaults`.
final class KinescopeDownloadsController: NSObject, KinescopeVideoDownloadableDelegate {

  private static let storageKey = "io.kinescope.reactnative.downloads"

  private let emit: ([String: Any]) -> Void
  private var records: [String: [String: Any]]
  private var isAttached = false
  private var lastEmittedProgress: [String: Double] = [:]

  init(emit: @escaping ([String: Any]) -> Void) {
    self.emit = emit
    self.records = UserDefaults.standard.dictionary(forKey: Self.storageKey) as? [String: [String: Any]] ?? [:]
    super.init()
  }

  private var downloader: KinescopeVideoDownloadable? {
    KinescopeSDKConfigurator.ensureConfigured()
    return Kinescope.shared.videoDownloader
  }

  func attach() {
    guard !isAttached, let downloader else {
      return
    }
    isAttached = true
    downloader.add(delegate: self)
  }

  // MARK: Commands

  func qualities(videoId: String,
                 drmAuthToken: String,
                 resolve: @escaping (Any?) -> Void,
                 reject: @escaping (String, String, Error?) -> Void) {
    loadVideo(videoId: videoId, drmAuthToken: drmAuthToken, reject: reject) { video in
      KinescopeOffline.qualities(for: video) { qualities in
        resolve(qualities.map { ["name": $0.name, "height": $0.height] })
      }
    }
  }

  func start(videoId: String,
             height: Int,
             drmAuthToken: String,
             resolve: @escaping (Any?) -> Void,
             reject: @escaping (String, String, Error?) -> Void) {
    attach()
    loadVideo(videoId: videoId, drmAuthToken: drmAuthToken, reject: reject) { [weak self] video in
      guard let self, let downloader = self.downloader else {
        reject("DOWNLOAD_UNAVAILABLE", "Kinescope downloader is not available", nil)
        return
      }
      guard let url = URL(string: video.hlsLink), !video.hlsLink.isEmpty else {
        reject("NO_STREAM", "The video has no HLS stream to download", nil)
        return
      }
      self.records[videoId] = [
        "title": video.title,
        "duration": video.duration,
        "posterUrl": video.poster?.url ?? "",
        "height": height,
        "state": "queued",
        "progress": 0.0,
        "error": "",
      ]
      self.save()
      downloader.enqueueDownload(videoId: videoId,
                                 url: url,
                                 video: video,
                                 minimumHeight: height > 0 ? height : nil)
      self.emitChange(videoId)
      resolve(nil)
    }
  }

  func pause(videoId: String) {
    downloader?.pauseDownload(videoId: videoId)
    update(videoId, state: "paused")
  }

  func resume(videoId: String) {
    downloader?.resumeDownload(videoId: videoId)
    update(videoId, state: "downloading")
  }

  func remove(videoId: String) -> Bool {
    guard let downloader else {
      return false
    }
    let wasDownloaded = downloader.isDownloaded(videoId: videoId)
    if !wasDownloaded, records[videoId] != nil {
      downloader.dequeueDownload(videoId: videoId)
    }
    let removed = downloader.delete(videoId: videoId)
    let known = records.removeValue(forKey: videoId) != nil
    save()
    emit(payload(videoId: videoId, record: ["state": "removed"]))
    return wasDownloaded ? removed : known
  }

  func removeAll() {
    guard let downloader else {
      return
    }
    for (videoId, record) in records where (record["state"] as? String) != "completed" {
      downloader.dequeueDownload(videoId: videoId)
    }
    let ids = Set(records.keys).union(downloader.downloadedList())
    downloader.clear()
    records = [:]
    save()
    ids.forEach { emit(payload(videoId: $0, record: ["state": "removed"])) }
  }

  func list() -> [[String: Any]] {
    let downloaded = Set(downloader?.downloadedList() ?? [])
    var result: [[String: Any]] = []
    var changed = false
    for (videoId, var record) in records {
      let state = record["state"] as? String
      if downloaded.contains(videoId), state != "completed" {
        record["state"] = "completed"
        record["progress"] = 1.0
        records[videoId] = record
        changed = true
      } else if state == "completed", !downloaded.contains(videoId) {
        // Deleted outside of this module.
        records.removeValue(forKey: videoId)
        changed = true
        continue
      }
      result.append(payload(videoId: videoId, record: record))
    }
    for videoId in downloaded where records[videoId] == nil {
      result.append(payload(videoId: videoId, record: ["state": "completed", "progress": 1.0]))
    }
    if changed {
      save()
    }
    return result
  }

  // MARK: KinescopeVideoDownloadableDelegate

  func videoDownloadProgress(videoId: String, progress: Double) {
    DispatchQueue.main.async {
      // A callback the SDK queued before `remove()` must not bring the record back.
      guard self.records[videoId] != nil else {
        return
      }
      let value = KinescopeMappings.downloadProgress(progress)
      let last = self.lastEmittedProgress[videoId] ?? -1
      self.records[videoId, default: [:]]["state"] = "downloading"
      self.records[videoId, default: [:]]["progress"] = value
      guard value - last >= 0.01 || value >= 1 else {
        return
      }
      self.lastEmittedProgress[videoId] = value
      self.save()
      self.emitChange(videoId)
    }
  }

  func videoDownloadError(videoId: String, error: KinescopeDownloadError) {
    DispatchQueue.main.async {
      guard self.records[videoId] != nil else {
        return
      }
      self.records[videoId, default: [:]]["state"] = "failed"
      self.records[videoId, default: [:]]["error"] = Self.describe(error)
      self.save()
      self.emitChange(videoId)
    }
  }

  func videoDownloadComplete(videoId: String) {
    DispatchQueue.main.async {
      guard self.records[videoId] != nil else {
        return
      }
      self.records[videoId, default: [:]]["state"] = "completed"
      self.records[videoId, default: [:]]["progress"] = 1.0
      self.records[videoId, default: [:]]["error"] = ""
      self.lastEmittedProgress.removeValue(forKey: videoId)
      self.save()
      self.emitChange(videoId)
    }
  }

  // MARK: Helpers

  private func loadVideo(videoId: String,
                         drmAuthToken: String,
                         reject: @escaping (String, String, Error?) -> Void,
                         completion: @escaping (KinescopeVideo) -> Void) {
    KinescopeSDKConfigurator.ensureConfigured()
    guard let inspector = Kinescope.shared.inspector else {
      reject("NOT_CONFIGURED", "Kinescope SDK is not configured", nil)
      return
    }
    inspector.video(id: videoId,
                    drmAuthToken: drmAuthToken.isEmpty ? nil : drmAuthToken,
                    onSuccess: { video in
                      DispatchQueue.main.async { completion(video) }
                    },
                    onError: { error in
                      DispatchQueue.main.async {
                        reject("LOAD_FAILED", Self.describe(error), error)
                      }
                    })
  }

  private func update(_ videoId: String, state: String) {
    guard records[videoId] != nil else {
      return
    }
    records[videoId]?["state"] = state
    save()
    emitChange(videoId)
  }

  private func emitChange(_ videoId: String) {
    emit(payload(videoId: videoId, record: records[videoId] ?? [:]))
  }

  private func payload(videoId: String, record: [String: Any]) -> [String: Any] {
    let posterPath = record["state"] as? String == "completed"
      ? downloader?.posterLocation(by: videoId)?.absoluteString
      : nil
    return [
      "videoId": videoId,
      "state": record["state"] as? String ?? "queued",
      "progress": record["progress"] as? Double ?? 0,
      "bytesDownloaded": 0.0,
      "title": record["title"] as? String ?? "",
      "duration": record["duration"] as? Double ?? 0,
      "posterUrl": posterPath ?? record["posterUrl"] as? String ?? "",
      "height": Double(record["height"] as? Int ?? 0),
      "error": record["error"] as? String ?? "",
    ]
  }

  private func save() {
    UserDefaults.standard.set(records, forKey: Self.storageKey)
  }

  private static func describe(_ error: Error) -> String {
    KinescopeMappings.describe(error)
  }
}
