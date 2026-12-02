import AVFoundation
import Foundation
import KinescopeSDK

/// Pure mappings between the JS API and the SDK, kept apart from the views for unit tests.
enum KinescopeMappings {

  /// `User-Agent` of every Kinescope request:
  /// `KinescopeReactNative/2.0.0 (iOS 26.6; ios-kinescope-player 1.0.5)`.
  static func userAgent(version: String, osVersion: String, sdkVersion: String) -> String {
    "KinescopeReactNative/\(version) (iOS \(osVersion); ios-kinescope-player \(sdkVersion))"
  }

  /// `quality` prop → a name `KinescopeVideoPlayer.selectQuality(named:)` reads right:
  /// `auto`, `audio` or `720p`. The SDK joins every digit of the name, so `1080p60` would be 108060.
  static func quality(_ raw: String) -> String {
    let normalized = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    if normalized.isEmpty || normalized == "auto" {
      return "auto"
    }
    if normalized.hasPrefix("audio") {
      return "audio"
    }
    guard let range = normalized.range(of: "[0-9]+", options: .regularExpression) else {
      return "auto"
    }
    return "\(normalized[range])p"
  }

  /// Name of the rendition with this picture size, from the names the player offers
  /// (`1080p`, …). A portrait rendition is named by its long side.
  static func qualityName(width: Int, height: Int, names: [String]) -> String {
    let match = names.first { name in
      guard let range = name.range(of: "[0-9]+", options: .regularExpression),
            let value = Int(name[range]) else {
        return false
      }
      return value == height || value == width
    }
    return match ?? "\(height)p"
  }

  /// Buttons of the player chrome to hide for the props.
  static func disabledOptions(showFullscreenButton: Bool,
                              canPresentFullscreen: Bool,
                              pictureInPicture: Bool,
                              showSettingsButton: Bool,
                              showChaptersButton: Bool,
                              showSubtitlesButton: Bool = true,
                              showAttachments: Bool,
                              airPlay: Bool) -> [KinescopePlayerOption] {
    // Downloads go through `KinescopeDownloads`, which keeps the state the app shows.
    var options: [KinescopePlayerOption] = [.download]
    if !showFullscreenButton || !canPresentFullscreen {
      options.append(.fullscreen)
    }
    if !pictureInPicture {
      options.append(.pip)
    }
    if !showSettingsButton {
      options.append(.settings)
    }
    if !showChaptersButton {
      options.append(.chapters)
    }
    if !showSubtitlesButton {
      options.append(.subtitles)
    }
    if !showAttachments {
      options.append(.attachments)
    }
    if !airPlay {
      options.append(.airPlay)
    }
    return options
  }

  /// Image URI from `Image.resolveAssetSource`: a URL (`file://`, `http://`) or a file path.
  static func imageURL(_ uri: String) -> URL? {
    let trimmed = uri.trimmingCharacters(in: .whitespacesAndNewlines)
    guard !trimmed.isEmpty else {
      return nil
    }
    if let url = URL(string: trimmed), url.scheme != nil {
      return url
    }
    return URL(fileURLWithPath: trimmed)
  }

  /// `resizeMode` prop → video gravity.
  static func gravity(_ resizeMode: String) -> AVLayerVideoGravity {
    switch resizeMode {
    case "cover":
      return .resizeAspectFill
    case "stretch":
      return .resize
    default:
      return .resizeAspect
    }
  }

  /// `https://` and a trailing `/` for a host such as `video.example.com`.
  static func normalizedEndpoint(_ value: String) -> String {
    var endpoint = value.contains("://") ? value : "https://\(value)"
    if !endpoint.hasSuffix("/") {
      endpoint += "/"
    }
    return endpoint
  }

  /// SDK download progress (0…100) → 0…1.
  static func downloadProgress(_ percent: Double) -> Double {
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
