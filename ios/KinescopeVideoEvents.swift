import AVKit
import KinescopeSDK
import UIKit

/// The events of `<KinescopeVideo />` and what JS has already heard, so that a state goes to it
/// once: `onLoad` once per video, `onBuffer`, `onPlaybackStateChanged` and `onQualityChange`
/// on a change only, `onProgress` at the `progressUpdateInterval` pace.
final class KinescopeVideoEvents {
  private let send: (String, [String: Any]) -> Void

  private var didEmitLoad = false
  private var isPlaying = false
  private var isBuffering = false
  private var lastProgressEmit: CFTimeInterval = 0
  private var lastQuality: String?

  /// Position of the last `onProgress`, for `seekBy` while AVPlayer has no time.
  private(set) var lastKnownTime: TimeInterval = 0
  /// End of the buffered range, for `onProgress`.
  var playableDuration: TimeInterval = 0
  /// Size of the picture, for `onLoad`.
  var presentationSize: CGSize = .zero

  init(send: @escaping (String, [String: Any]) -> Void) {
    self.send = send
  }

  /// A new video: every state is new to JS.
  func reset() {
    didEmitLoad = false
    isPlaying = false
    isBuffering = false
    lastProgressEmit = 0
    lastQuality = nil
    lastKnownTime = 0
    playableDuration = 0
    presentationSize = .zero
  }

  func emit(_ event: String, _ payload: [String: Any] = [:]) {
    send(event, payload)
  }

  func error(_ error: Error?, code: String, fallback: String) {
    emit("onError", ["message": error?.localizedDescription ?? fallback, "code": code])
  }

  func loadIfNeeded(_ player: KinescopeVideoPlayer) {
    guard !didEmitLoad else {
      return
    }
    didEmitLoad = true
    emit("onLoad", [
      "duration": player.duration ?? 0,
      "currentTime": player.currentTime,
      "naturalWidth": Double(presentationSize.width),
      "naturalHeight": Double(presentationSize.height),
      "qualities": player.availableQualities,
      "subtitles": player.subtitleTitles,
      "audioTracks": player.audioTracks,
    ])
  }

  /// `onProgress` at most once per [intervalMs], or now with [force].
  func progress(_ time: TimeInterval, of player: KinescopeVideoPlayer, intervalMs: Double, force: Bool = false) {
    lastKnownTime = time
    let now = CACurrentMediaTime()
    guard force || now - lastProgressEmit >= max(intervalMs, 16) / 1000 else {
      return
    }
    lastProgressEmit = now
    emit("onProgress", [
      "currentTime": time,
      "playableDuration": playableDuration,
      "seekableDuration": player.duration ?? 0,
    ])
  }

  func setPlaying(_ playing: Bool) {
    guard isPlaying != playing else {
      return
    }
    isPlaying = playing
    emit("onPlaybackStateChanged", ["isPlaying": playing])
  }

  func setBuffering(_ buffering: Bool) {
    guard isBuffering != buffering else {
      return
    }
    isBuffering = buffering
    emit("onBuffer", ["isBuffering": buffering])
  }

  func quality(_ quality: String) {
    guard quality != lastQuality else {
      return
    }
    lastQuality = quality
    emit("onQualityChange", ["quality": quality])
  }

  /// Name of the rendition with this picture size, from the names the player offers
  /// (`1080p`, …). A portrait rendition is named by its long side.
  static func renditionName(width: Int, height: Int, names: [String]) -> String {
    let match = names.first { name in
      guard let range = name.range(of: "[0-9]+", options: .regularExpression),
            let value = Int(name[range]) else {
        return false
      }
      return value == height || value == width
    }
    return match ?? "\(height)p"
  }
}

/// `onPictureInPictureChange` from the PiP controller of the SDK.
final class KinescopePictureInPictureObserver: NSObject, AVPictureInPictureControllerDelegate {
  var onChange: ((Bool) -> Void)?

  func pictureInPictureControllerDidStartPictureInPicture(_ controller: AVPictureInPictureController) {
    onChange?(true)
  }

  func pictureInPictureControllerDidStopPictureInPicture(_ controller: AVPictureInPictureController) {
    onChange?(false)
  }
}
