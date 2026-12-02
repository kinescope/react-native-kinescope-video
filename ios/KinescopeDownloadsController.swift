import Foundation
import KinescopeSDK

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
      let value = Self.progress(fromPercent: progress)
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

  /// SDK download progress (0…100) → 0…1.
  static func progress(fromPercent percent: Double) -> Double {
    min(max(percent / 100, 0), 1)
  }

  /// Text for the `error` of a download and for rejected promises.
  static func describe(_ error: Error) -> String {
    switch error {
    case KinescopeDownloadError.network:
      return "Network error"
    case KinescopeDownloadError.notFound:
      return "Not found"
    case KinescopeDownloadError.denied:
      return "Access denied"
    case KinescopeDownloadError.unknown(let underlying):
      return underlying.localizedDescription
    case KinescopeInspectError.network:
      return "Network error"
    case KinescopeInspectError.notFound:
      return "Video not found"
    case KinescopeInspectError.denied:
      return "Access denied"
    case KinescopeInspectError.unknown(let underlying):
      return underlying.localizedDescription
    default:
      return error.localizedDescription
    }
  }
}
