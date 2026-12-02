import UIKit

/// `keepScreenOn` of one player. The screen stays on while at least one player holds it, and the
/// app's own `isIdleTimerDisabled` comes back when the last one lets go.
final class KinescopeScreenAwake {
  private static var holders = 0
  private static var appValue = false

  private var holds = false

  /// Holds the screen on, or lets it go.
  func hold(_ on: Bool) {
    guard on != holds else {
      return
    }
    holds = on
    on ? Self.acquire() : Self.release()
  }

  deinit {
    hold(false)
  }

  private static func acquire() {
    if holders == 0 {
      appValue = UIApplication.shared.isIdleTimerDisabled
      UIApplication.shared.isIdleTimerDisabled = true
    }
    holders += 1
  }

  private static func release() {
    guard holders > 0 else {
      return
    }
    holders -= 1
    if holders == 0 {
      UIApplication.shared.isIdleTimerDisabled = appValue
    }
  }
}
