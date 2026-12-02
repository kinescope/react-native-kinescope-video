import KinescopeSDK

/// SDK: the iOS player loads a video only on `play()`, and a paused load keeps its spinner on.
/// A paused video is loaded by playing it muted up to its first frame and pausing at its start
/// position, like the "warm start" of the SDK example. While it runs the player is silent, sends
/// no analytics and does not `autopause` other players, and its playback is not the viewer's.
/// Remove it once the SDK can load a paused video.
final class KinescopeWarmStart {
  private(set) var isRunning = false

  /// Starts loading; `preload="none"` loads nothing, the view shows the poster and the play button.
  func begin(_ player: KinescopeVideoPlayer, preload: String) {
    guard preload != "none" else {
      return
    }
    isRunning = true
    player.autopause = false
    player.doNotTrack = true
    player.setVolume(0)
    player.play()
  }

  /// The SDK reveals the picture once the time moves by 0.12 s.
  func isPastFirstFrame(_ time: TimeInterval, start: TimeInterval) -> Bool {
    time - start >= 0.2
  }

  func finish(_ player: KinescopeVideoPlayer, at start: TimeInterval) {
    guard isRunning else {
      return
    }
    isRunning = false
    player.pause()
    player.seek(to: start)
  }

  /// Playback goes on from here. `true` when a warm start was running.
  func cancel() -> Bool {
    guard isRunning else {
      return false
    }
    isRunning = false
    return true
  }
}
