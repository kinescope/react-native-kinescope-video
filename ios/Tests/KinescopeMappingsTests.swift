import AVFoundation
import KinescopeSDK
import UIKit
import XCTest
@testable import ReactNativeKinescopeVideo

final class KinescopeMappingsTests: XCTestCase {

  func testQuality() {
    XCTAssertEqual(KinescopeMappings.quality("auto"), "auto")
    XCTAssertEqual(KinescopeMappings.quality(""), "auto")
    XCTAssertEqual(KinescopeMappings.quality(" AUTO "), "auto")
    XCTAssertEqual(KinescopeMappings.quality("audio"), "audio")
    XCTAssertEqual(KinescopeMappings.quality("720p"), "720p")
    XCTAssertEqual(KinescopeMappings.quality("1080p60"), "1080p")
    XCTAssertEqual(KinescopeMappings.quality("360"), "360p")
    XCTAssertEqual(KinescopeMappings.quality("best"), "auto")
  }

  func testQualityNameFromPictureSize() {
    let names = ["auto", "1080p", "720p", "480p", "audio"]
    XCTAssertEqual(KinescopeMappings.qualityName(width: 1280, height: 720, names: names), "720p")
    XCTAssertEqual(KinescopeMappings.qualityName(width: 480, height: 854, names: ["854p"]), "854p")
    XCTAssertEqual(KinescopeMappings.qualityName(width: 640, height: 360, names: names), "360p")
  }

  func testDisabledOptionsByDefaultHideOnlyDownload() {
    let options = KinescopeMappings.disabledOptions(showFullscreenButton: true,
                                                    canPresentFullscreen: true,
                                                    pictureInPicture: true,
                                                    showSettingsButton: true,
                                                    showChaptersButton: true,
                                                    showAttachments: true,
                                                    airPlay: true)
    XCTAssertEqual(options, [.download])
  }

  func testDisabledOptionsForEveryProp() {
    let options = KinescopeMappings.disabledOptions(showFullscreenButton: true,
                                                    canPresentFullscreen: true,
                                                    pictureInPicture: false,
                                                    showSettingsButton: false,
                                                    showChaptersButton: false,
                                                    showSubtitlesButton: false,
                                                    showAttachments: false,
                                                    airPlay: false)
    XCTAssertEqual(options, [.download, .pip, .settings, .chapters, .subtitles, .attachments, .airPlay])
  }

  func testImageURL() {
    XCTAssertNil(KinescopeMappings.imageURL(" "))
    XCTAssertEqual(KinescopeMappings.imageURL("file:///app/assets/poster.png")?.isFileURL, true)
    XCTAssertEqual(KinescopeMappings.imageURL("http://localhost:8081/assets/poster.png")?.scheme, "http")
    XCTAssertEqual(KinescopeMappings.imageURL("/var/app/poster.png"), URL(fileURLWithPath: "/var/app/poster.png"))
  }

  func testFullscreenButtonIsHiddenWhenTheAppCannotTurnToLandscape() {
    let hiddenByProp = KinescopeMappings.disabledOptions(showFullscreenButton: false, canPresentFullscreen: true,
                                                         pictureInPicture: true, showSettingsButton: true,
                                                         showChaptersButton: true, showAttachments: true, airPlay: true)
    let hiddenByApp = KinescopeMappings.disabledOptions(showFullscreenButton: true, canPresentFullscreen: false,
                                                        pictureInPicture: true, showSettingsButton: true,
                                                        showChaptersButton: true, showAttachments: true, airPlay: true)
    XCTAssertTrue(hiddenByProp.contains(.fullscreen))
    XCTAssertTrue(hiddenByApp.contains(.fullscreen))
  }

  func testGravity() {
    XCTAssertEqual(KinescopeMappings.gravity("contain"), .resizeAspect)
    XCTAssertEqual(KinescopeMappings.gravity("cover"), .resizeAspectFill)
    XCTAssertEqual(KinescopeMappings.gravity("stretch"), .resize)
    XCTAssertEqual(KinescopeMappings.gravity("unknown"), .resizeAspect)
  }

  func testNormalizedEndpoint() {
    XCTAssertEqual(KinescopeMappings.normalizedEndpoint("video.example.com"), "https://video.example.com/")
    XCTAssertEqual(KinescopeMappings.normalizedEndpoint("https://video.example.com/"), "https://video.example.com/")
    XCTAssertEqual(KinescopeMappings.normalizedEndpoint("http://localhost:8080"), "http://localhost:8080/")
  }

  func testDownloadProgress() {
    XCTAssertEqual(KinescopeMappings.downloadProgress(42), 0.42, accuracy: 1e-9)
    XCTAssertEqual(KinescopeMappings.downloadProgress(150), 1)
    XCTAssertEqual(KinescopeMappings.downloadProgress(-5), 0)
  }

  func testErrorDescriptions() {
    XCTAssertEqual(KinescopeMappings.describe(KinescopeDownloadError.network), "Network error")
    XCTAssertEqual(KinescopeMappings.describe(KinescopeDownloadError.notFound), "Not found")
    XCTAssertEqual(KinescopeMappings.describe(KinescopeDownloadError.denied), "Access denied")
    XCTAssertEqual(KinescopeMappings.describe(KinescopeInspectError.notFound), "Video not found")
    let underlying = NSError(domain: "test", code: 1, userInfo: [NSLocalizedDescriptionKey: "Disk full"])
    XCTAssertEqual(KinescopeMappings.describe(KinescopeDownloadError.unknown(underlying)), "Disk full")
  }
}

final class KinescopeVideoOrientationTests: XCTestCase {

  func testKeepsTheAppMaskWithoutFullscreen() {
    let mask = KinescopeVideoOrientation.supportedInterfaceOrientations(for: nil, default: .portrait)
    XCTAssertEqual(mask, .portrait)
    XCTAssertTrue(KinescopeVideoOrientation.isInstalled)
    XCTAssertTrue(KinescopeVideoOrientation.canPresentLandscape(in: nil))
  }
}

final class KinescopeSDKConfiguratorTests: XCTestCase {

  func testConfiguresTheSDK() {
    KinescopeSDKConfigurator.configure(referer: "https://site/", endpoint: "video.example.com")
    XCTAssertEqual(KinescopeSDKConfigurator.referer, "https://site/")
    XCTAssertEqual(KinescopeSDKConfigurator.endpoint, "https://video.example.com/")
    XCTAssertEqual(Kinescope.shared.config?.userAgent, KinescopeSDKConfigurator.userAgent)
    XCTAssertNotNil(Kinescope.shared.videoDownloader)
  }

  func testBlankValuesAreNil() {
    KinescopeSDKConfigurator.configure(referer: "  ", endpoint: "")
    XCTAssertNil(KinescopeSDKConfigurator.referer)
    XCTAssertNil(KinescopeSDKConfigurator.endpoint)
  }

  func testUserAgentNamesTheBridgeVersionAndPlatform() {
    XCTAssertEqual(KinescopeMappings.userAgent(version: "2.0.0", osVersion: "26.6", sdkVersion: "1.0.5"),
                   "KinescopeReactNative/2.0.0 (iOS 26.6; ios-kinescope-player 1.0.5)")
    let userAgent = KinescopeSDKConfigurator.userAgent
    XCTAssertTrue(userAgent.hasPrefix("KinescopeReactNative/\(KinescopeReactNativeVersion.version) (iOS "))
    XCTAssertTrue(userAgent.hasSuffix("; ios-kinescope-player \(Kinescope.sdkVersion))"))
  }
}

final class KinescopeVideoViewImplTests: XCTestCase {

  func testAnEmptyVideoIdCreatesNoPlayer() {
    let view = KinescopeVideoViewImpl(frame: CGRect(x: 0, y: 0, width: 320, height: 180))
    let delegate = RecordingDelegate()
    view.delegate = delegate
    view.videoId = ""
    view.commitChanges()
    XCTAssertTrue(delegate.events.isEmpty)
  }

  func testAVideoStartsLoading() {
    let view = KinescopeVideoViewImpl(frame: CGRect(x: 0, y: 0, width: 320, height: 180))
    let delegate = RecordingDelegate()
    view.delegate = delegate
    view.videoId = "https://kinescope.io/embed/4CCHqgs4MkL33akyL7jJtS"
    view.preload = "none"
    view.commitChanges()
    XCTAssertEqual(delegate.events.first, "onLoadStart")
    view.destroy()
  }

  func testOfflineWithoutADownloadReportsAnError() {
    let view = KinescopeVideoViewImpl(frame: CGRect(x: 0, y: 0, width: 320, height: 180))
    let delegate = RecordingDelegate()
    view.delegate = delegate
    view.videoId = "not-downloaded-video"
    view.offline = true
    view.commitChanges()
    XCTAssertEqual(delegate.events, ["onError"])
    XCTAssertEqual(delegate.payloads.first?["code"] as? String, "NOT_DOWNLOADED")
  }
}

private final class RecordingDelegate: NSObject, KinescopeVideoViewImplDelegate {
  var events: [String] = []
  var payloads: [[String: Any]] = []

  func kinescopeVideoView(_ view: KinescopeVideoViewImpl, didEmit event: String, payload: [String: Any]) {
    events.append(event)
    payloads.append(payload)
  }
}
