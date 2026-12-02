import AVFoundation
import KinescopeSDK
import UIKit

/// The look of the player view, from the props. A new layout rebuilds the player view, so it is
/// set only when it changes: compare with `==`.
struct KinescopePlayerLayout: Equatable {
  var controls: Bool
  var pictureInPicture: Bool
  var accentColor: UIColor?
  var showHeader: Bool
  var transparent: Bool
  var showDefaultPoster: Bool
  var resizeMode: String
  var showSeekBar: Bool
  var showDuration: Bool
  var showPlayPauseButton: Bool
  var fullscreenOnRotate: Bool
  var showLiveAwaitingCover: Bool
  var defaultPoster: UIImage?
  var liveAwaitingCover: UIImage?

  /// An image that loads later counts only when it is shown, so an unused one does not rebuild
  /// the player view during playback.
  static func == (lhs: Self, rhs: Self) -> Bool {
    lhs.controls == rhs.controls &&
      lhs.pictureInPicture == rhs.pictureInPicture &&
      lhs.accentColor == rhs.accentColor &&
      lhs.showHeader == rhs.showHeader &&
      lhs.transparent == rhs.transparent &&
      lhs.showDefaultPoster == rhs.showDefaultPoster &&
      lhs.resizeMode == rhs.resizeMode &&
      lhs.showSeekBar == rhs.showSeekBar &&
      lhs.showDuration == rhs.showDuration &&
      lhs.showPlayPauseButton == rhs.showPlayPauseButton &&
      lhs.fullscreenOnRotate == rhs.fullscreenOnRotate &&
      lhs.showLiveAwaitingCover == rhs.showLiveAwaitingCover &&
      lhs.shownDefaultPoster == rhs.shownDefaultPoster &&
      lhs.shownLiveAwaitingCover == rhs.shownLiveAwaitingCover
  }

  private var shownDefaultPoster: ObjectIdentifier? {
    showDefaultPoster ? defaultPoster.map(ObjectIdentifier.init) : nil
  }

  private var shownLiveAwaitingCover: ObjectIdentifier? {
    showLiveAwaitingCover ? liveAwaitingCover.map(ObjectIdentifier.init) : nil
  }

  func configuration() -> KinescopePlayerViewConfiguration {
    let builder = KinescopePlayerViewConfiguration.builder()
      .setGravity(Self.videoGravity(resizeMode))
      .setPictureInPicture(pictureInPicture)
      .setFullscreenOnRotate(fullscreenOnRotate)
      .setShowsDefaultPoster(showDefaultPoster)
      .setDefaultPoster(defaultPoster)
      // An empty image in place of the built-in cover: the SDK has no switch for it.
      .setLiveAwaitingCover(showLiveAwaitingCover ? liveAwaitingCover : UIImage())
      .setTransparentBackground(transparent)

    guard controls else {
      return builder
        .setOverlay(nil)
        .setControlPanel(nil)
        .setShadowOverlay(nil)
        .build()
    }

    var overlay = KinescopePlayerOverlayConfiguration.builder()
      .setShowsHeader(showHeader)
      .setShowsPlayPauseButton(showPlayPauseButton)
    var timeline = KinescopePlayerTimelineConfiguration.builder()
    if let accentColor {
      overlay = overlay.setPlayBackgroundColor(accentColor)
      timeline = timeline.setActiveColor(accentColor)
    }
    let controlPanel = KinescopeControlPanelConfiguration.builder()
      .setTimeline(timeline.build())
      .setShowsTimeline(showSeekBar)
      .setShowsTimeIndicator(showDuration)
      .build()
    return builder
      .setOverlay(overlay.build())
      .setControlPanel(controlPanel)
      .build()
  }

  /// `resizeMode` prop → video gravity.
  static func videoGravity(_ resizeMode: String) -> AVLayerVideoGravity {
    switch resizeMode {
    case "cover":
      return .resizeAspectFill
    case "stretch":
      return .resize
    default:
      return .resizeAspect
    }
  }
}

/// The images of the layout (`defaultPoster`, `liveAwaitingCover`), loaded from their URIs off
/// the main thread. [onLoad] runs on the main thread when one is ready.
final class KinescopeLayoutImages {
  private(set) var defaultPoster: UIImage?
  private(set) var liveAwaitingCover: UIImage?
  var onLoad: (() -> Void)?

  private var defaultPosterUri = ""
  private var liveAwaitingCoverUri = ""

  /// Loads the images whose URI changed; an empty URI drops the image.
  func load(defaultPosterUri: String, liveAwaitingCoverUri: String) {
    if self.defaultPosterUri != defaultPosterUri {
      self.defaultPosterUri = defaultPosterUri
      defaultPoster = nil
      Self.loadImage(defaultPosterUri) { [weak self] image in
        guard let self, self.defaultPosterUri == defaultPosterUri else {
          return
        }
        self.defaultPoster = image
        self.onLoad?()
      }
    }
    if self.liveAwaitingCoverUri != liveAwaitingCoverUri {
      self.liveAwaitingCoverUri = liveAwaitingCoverUri
      liveAwaitingCover = nil
      Self.loadImage(liveAwaitingCoverUri) { [weak self] image in
        guard let self, self.liveAwaitingCoverUri == liveAwaitingCoverUri else {
          return
        }
        self.liveAwaitingCover = image
        self.onLoad?()
      }
    }
  }

  private static func loadImage(_ uri: String, completion: @escaping (UIImage?) -> Void) {
    guard let url = imageURL(uri) else {
      return
    }
    DispatchQueue.global(qos: .userInitiated).async {
      let image = (try? Data(contentsOf: url)).flatMap { UIImage(data: $0, scale: UIScreen.main.scale) }
      DispatchQueue.main.async {
        completion(image)
      }
    }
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
}
