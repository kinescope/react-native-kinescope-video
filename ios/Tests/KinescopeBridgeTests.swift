import AVFoundation
import KinescopeSDK
import UIKit
import XCTest
@testable import ReactNativeKinescopeVideo

final class KinescopeVideoViewImplMappingTests: XCTestCase {

  func testQuality() {
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("auto"), "auto")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality(""), "auto")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality(" AUTO "), "auto")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("audio"), "audio")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("720p"), "720p")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("1080p60"), "1080p")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("360"), "360p")
    XCTAssertEqual(KinescopeVideoViewImpl.selectableQuality("best"), "auto")
  }

  func testDisabledOptionsByDefaultHideOnlyDownload() {
    let options = KinescopeVideoViewImpl.hiddenOptions(showFullscreenButton: true,
                                                    canPresentFullscreen: true,
                                                    pictureInPicture: true,
                                                    showSettingsButton: true,
                                                    showChaptersButton: true,
                                                    showAttachments: true,
                                                    airPlay: true)
    XCTAssertEqual(options, [.download])
  }

  func testDisabledOptionsForEveryProp() {
    let options = KinescopeVideoViewImpl.hiddenOptions(showFullscreenButton: true,
                                                    canPresentFullscreen: true,
                                                    pictureInPicture: false,
                                                    showSettingsButton: false,
                                                    showChaptersButton: false,
                                                    showSubtitlesButton: false,
                                                    showAttachments: false,
                                                    airPlay: false)
    XCTAssertEqual(options, [.download, .pip, .settings, .chapters, .subtitles, .attachments, .airPlay])
  }

  func testFullscreenButtonIsHiddenWhenTheAppCannotTurnToLandscape() {
    let hiddenByProp = KinescopeVideoViewImpl.hiddenOptions(showFullscreenButton: false, canPresentFullscreen: true,
                                                         pictureInPicture: true, showSettingsButton: true,
                                                         showChaptersButton: true, showAttachments: true, airPlay: true)
    let hiddenByApp = KinescopeVideoViewImpl.hiddenOptions(showFullscreenButton: true, canPresentFullscreen: false,
                                                        pictureInPicture: true, showSettingsButton: true,
                                                        showChaptersButton: true, showAttachments: true, airPlay: true)
    XCTAssertTrue(hiddenByProp.contains(.fullscreen))
    XCTAssertTrue(hiddenByApp.contains(.fullscreen))
  }
}

final class KinescopeVideoEventsTests: XCTestCase {

  func testQualityNameFromPictureSize() {
    let names = ["auto", "1080p", "720p", "480p", "audio"]
    XCTAssertEqual(KinescopeVideoEvents.renditionName(width: 1280, height: 720, names: names), "720p")
    XCTAssertEqual(KinescopeVideoEvents.renditionName(width: 480, height: 854, names: ["854p"]), "854p")
    XCTAssertEqual(KinescopeVideoEvents.renditionName(width: 640, height: 360, names: names), "360p")
  }
}

final class KinescopePlayerLayoutTests: XCTestCase {

  func testGravity() {
    XCTAssertEqual(KinescopePlayerLayout.videoGravity("contain"), .resizeAspect)
    XCTAssertEqual(KinescopePlayerLayout.videoGravity("cover"), .resizeAspectFill)
    XCTAssertEqual(KinescopePlayerLayout.videoGravity("stretch"), .resize)
    XCTAssertEqual(KinescopePlayerLayout.videoGravity("unknown"), .resizeAspect)
  }

  private func layout(showDefaultPoster: Bool = true, defaultPoster: UIImage? = nil) -> KinescopePlayerLayout {
    KinescopePlayerLayout(controls: true, pictureInPicture: true, accentColor: nil, showHeader: true,
                          transparent: false, showDefaultPoster: showDefaultPoster, resizeMode: "contain",
                          showSeekBar: true, showDuration: true, showPlayPauseButton: true,
                          fullscreenOnRotate: false, showLiveAwaitingCover: true,
                          defaultPoster: defaultPoster, liveAwaitingCover: nil)
  }

  func testAnImageCountsByIdentityWhenShown() {
    let poster = UIImage()
    XCTAssertEqual(layout(defaultPoster: poster), layout(defaultPoster: poster))
    XCTAssertNotEqual(layout(defaultPoster: poster), layout(defaultPoster: UIImage()))
    XCTAssertNotEqual(layout(defaultPoster: poster), layout())
  }

  func testAHiddenImageDoesNotRebuildTheLayout() {
    XCTAssertEqual(layout(showDefaultPoster: false, defaultPoster: UIImage()), layout(showDefaultPoster: false))
    XCTAssertNotEqual(layout(showDefaultPoster: false), layout())
  }
}

final class KinescopeLayoutImagesTests: XCTestCase {

  func testImageURL() {
    XCTAssertNil(KinescopeLayoutImages.imageURL(" "))
    XCTAssertEqual(KinescopeLayoutImages.imageURL("file:///app/assets/poster.png")?.isFileURL, true)
    XCTAssertEqual(KinescopeLayoutImages.imageURL("http://localhost:8081/assets/poster.png")?.scheme, "http")
    XCTAssertEqual(KinescopeLayoutImages.imageURL("/var/app/poster.png"), URL(fileURLWithPath: "/var/app/poster.png"))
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

  func testNormalizedEndpoint() {
    XCTAssertEqual(KinescopeSDKConfigurator.normalizedEndpoint("video.example.com"), "https://video.example.com/")
    XCTAssertEqual(KinescopeSDKConfigurator.normalizedEndpoint("https://video.example.com/"), "https://video.example.com/")
    XCTAssertEqual(KinescopeSDKConfigurator.normalizedEndpoint("http://localhost:8080"), "http://localhost:8080/")
  }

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
    XCTAssertEqual(KinescopeSDKConfigurator.makeUserAgent(version: "2.0.0", osVersion: "26.6", sdkVersion: "1.0.6"),
                   "KinescopeReactNative/2.0.0 (iOS 26.6; ios-kinescope-player 1.0.6)")
    let userAgent = KinescopeSDKConfigurator.userAgent
    XCTAssertTrue(userAgent.hasPrefix("KinescopeReactNative/\(KinescopeReactNativeVersion.version) (iOS "))
    XCTAssertTrue(userAgent.hasSuffix("; ios-kinescope-player \(Kinescope.sdkVersion))"))
  }
}

final class KinescopeDownloadsControllerTests: XCTestCase {

  func testDownloadProgress() {
    XCTAssertEqual(KinescopeDownloadsController.progress(fromPercent: 42), 0.42, accuracy: 1e-9)
    XCTAssertEqual(KinescopeDownloadsController.progress(fromPercent: 150), 1)
    XCTAssertEqual(KinescopeDownloadsController.progress(fromPercent: -5), 0)
  }

  func testErrorDescriptions() {
    XCTAssertEqual(KinescopeDownloadsController.describe(KinescopeDownloadError.network), "Network error")
    XCTAssertEqual(KinescopeDownloadsController.describe(KinescopeDownloadError.notFound), "Not found")
    XCTAssertEqual(KinescopeDownloadsController.describe(KinescopeDownloadError.denied), "Access denied")
    XCTAssertEqual(KinescopeDownloadsController.describe(KinescopeInspectError.notFound), "Video not found")
    let underlying = NSError(domain: "test", code: 1, userInfo: [NSLocalizedDescriptionKey: "Disk full"])
    XCTAssertEqual(KinescopeDownloadsController.describe(KinescopeDownloadError.unknown(underlying)), "Disk full")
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
