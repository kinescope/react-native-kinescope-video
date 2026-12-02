import AVFoundation
import AVKit
import KinescopeSDK
import UIKit

/// Receives the events of `KinescopeVideoViewImpl`. Implemented by the Fabric component view.
@objc(KinescopeVideoViewImplDelegate)
public protocol KinescopeVideoViewImplDelegate: AnyObject {
  func kinescopeVideoView(_ view: KinescopeVideoViewImpl, didEmit event: String, payload: [String: Any])
}

/// The native player behind `<KinescopeVideo />`: a `KinescopePlayerView` driven by a `KinescopeVideoPlayer`.
///
/// The component view sets the properties and calls `commitChanges()` once per props update,
/// so a change of several props applies in one pass.
@objc(KinescopeVideoViewImpl)
public final class KinescopeVideoViewImpl: UIView {

  @objc public weak var delegate: KinescopeVideoViewImplDelegate?

  // MARK: - Props

  @objc public var videoId = ""
  @objc public var drmAuthToken = ""
  @objc public var referer = ""
  @objc public var externalId = ""
  @objc public var paused = true
  @objc public var muted = false
  @objc public var volume: Float = 1
  @objc public var rate: Float = 1
  @objc public var repeatVideo = false
  @objc public var quality = "auto"
  @objc public var textTrack = ""
  @objc public var startTime: Double = -1
  @objc public var preload = "metadata"
  @objc public var controls = true
  @objc public var showFullscreenButton = true
  @objc public var pictureInPicture = true
  @objc public var accentColor: UIColor?
  @objc public var doNotTrack = false
  @objc public var autopause = false
  @objc public var playInBackground = false
  @objc public var progressUpdateInterval: Double = 250
  @objc public var offline = false
  @objc public var background = false
  @objc public var autofocus = false
  @objc public var showHeader = true
  @objc public var transparent = false
  @objc public var showDefaultPoster = true
  @objc public var resizeMode = "contain"
  @objc public var showPlaybackRate = true
  @objc public var showSettingsButton = true
  @objc public var showSeekBar = true
  @objc public var showDuration = true
  @objc public var showPlayPauseButton = true
  @objc public var showChaptersButton = true
  @objc public var showSubtitlesButton = true
  @objc public var showAttachments = true
  @objc public var keepScreenOn = false
  @objc public var showLiveAwaitingCover = true
  /// Image URIs from `Image.resolveAssetSource`: `file://` in release, Metro `http://` in debug.
  @objc public var defaultPosterUri = ""
  @objc public var liveAwaitingCoverUri = ""
  @objc public var fullscreenOnRotate = false
  @objc public var keyboardShortcuts = true
  @objc public var airPlay = true
  @objc public var nowPlaying = false
  @objc public var maxVideoHeight: Double = 0
  @objc public var audioTrack: Int = -1
  /// `[{ id, title, duration, posterUrl, shareUrl }]`
  @objc public var playlist: [[String: Any]] = []
  @objc public var playlistItemId = ""
  /// `[{ id, iosIcon }]`
  @objc public var customButtons: [[String: Any]] = []

  // MARK: - State

  private let playerView = KinescopePlayerView()
  private var holdsScreenOn = false
  private var requestedDefaultPosterUri = ""
  private var requestedLiveAwaitingCoverUri = ""
  private var defaultPosterImage: UIImage?
  private var liveAwaitingCoverImage: UIImage?
  private let pictureInPictureObserver = PictureInPictureObserver()
  private var player: KinescopeVideoPlayer?
  private var applied = AppliedProps()
  private var isLayoutApplied = false
  private var didEmitLoad = false
  private var isVideoLoaded = false
  /// A paused player plays muted until the first frame, see `prepareWithoutPlaying`.
  private var isWarmingUp = false
  private var ignoresNextSeekEvent = false
  private var isPlaying = false
  /// Position of the last `onProgress`, for `seekBy` while AVPlayer has no time.
  private var lastKnownTime: TimeInterval = 0
  private var isBuffering = false
  private var lastProgressEmit: CFTimeInterval = 0
  private var playableDuration: TimeInterval = 0
  private var presentationSize: CGSize = .zero
  private var lastQuality: String?

  /// Props a new player is created for: they go into `KinescopePlayerConfig` or are read when the video loads.
  private struct PlayerKey: Equatable {
    var videoId: String
    var drmAuthToken: String
    var referer: String
    var offline: Bool
    var background: Bool
    var autofocus: Bool
    var options: [String]
    var customButtons: [String]
  }

  /// Values that are already pushed to the player, to apply only what changed.
  private struct AppliedProps {
    var key: PlayerKey?
    var paused: Bool?
    var muted: Bool?
    var volume: Float?
    var rate: Float?
    var repeatVideo: Bool?
    var quality: String?
    var textTrack: String?
    var layout: [AnyHashable]?
    var maxVideoHeight: Double?
    var audioTrack: Int?
    var playlist: [String]?
  }

  // MARK: - Init

  public override init(frame: CGRect) {
    super.init(frame: frame)
    backgroundColor = .black
    playerView.translatesAutoresizingMaskIntoConstraints = false
    addSubview(playerView)
    NSLayoutConstraint.activate([
      playerView.topAnchor.constraint(equalTo: topAnchor),
      playerView.bottomAnchor.constraint(equalTo: bottomAnchor),
      playerView.leadingAnchor.constraint(equalTo: leadingAnchor),
      playerView.trailingAnchor.constraint(equalTo: trailingAnchor),
    ])
  }

  required init?(coder: NSCoder) {
    fatalError("init(coder:) has not been implemented")
  }

  // MARK: - Props

  private var playerKey: PlayerKey {
    PlayerKey(videoId: videoId,
              drmAuthToken: drmAuthToken,
              referer: referer,
              offline: offline,
              background: background,
              autofocus: autofocus,
              options: disabledOptions().map { "\($0)" },
              customButtons: customButtons.map { "\($0["id"] ?? "")|\($0["iosIcon"] ?? "")" })
  }

  /// Applies the props set since the previous call.
  @objc public func commitChanges() {
    backgroundColor = transparent ? .clear : .black
    updateKeepScreenOn()
    loadImagesIfNeeded()
    if player == nil || applied.key != playerKey {
      createPlayer()
      return
    }
    applyLayoutIfNeeded()
    applyRuntimeProps()
  }

  public override func didMoveToWindow() {
    super.didMoveToWindow()
    updateKeepScreenOn()
  }

  deinit {
    if holdsScreenOn {
      KinescopeScreenAwake.release()
    }
  }

  /// `keepScreenOn`: the screen stays on while the player is in a window, paused too.
  /// AVPlayer keeps it on by itself only while the video plays.
  private func updateKeepScreenOn() {
    let hold = keepScreenOn && window != nil
    guard hold != holdsScreenOn else {
      return
    }
    holdsScreenOn = hold
    if hold {
      KinescopeScreenAwake.acquire()
    } else {
      KinescopeScreenAwake.release()
    }
  }

  private func loadImagesIfNeeded() {
    if requestedDefaultPosterUri != defaultPosterUri {
      requestedDefaultPosterUri = defaultPosterUri
      defaultPosterImage = nil
      let uri = defaultPosterUri
      Self.loadImage(uri) { [weak self] image in
        guard let self, self.requestedDefaultPosterUri == uri else {
          return
        }
        self.defaultPosterImage = image
        self.applyLayoutIfNeeded()
      }
    }
    if requestedLiveAwaitingCoverUri != liveAwaitingCoverUri {
      requestedLiveAwaitingCoverUri = liveAwaitingCoverUri
      liveAwaitingCoverImage = nil
      let uri = liveAwaitingCoverUri
      Self.loadImage(uri) { [weak self] image in
        guard let self, self.requestedLiveAwaitingCoverUri == uri else {
          return
        }
        self.liveAwaitingCoverImage = image
        self.applyLayoutIfNeeded()
      }
    }
  }

  private static func loadImage(_ uri: String, completion: @escaping (UIImage?) -> Void) {
    guard let url = KinescopeMappings.imageURL(uri) else {
      return
    }
    DispatchQueue.global(qos: .userInitiated).async {
      let image = (try? Data(contentsOf: url)).flatMap { UIImage(data: $0, scale: UIScreen.main.scale) }
      DispatchQueue.main.async {
        completion(image)
      }
    }
  }

  // MARK: - Commands

  @objc public func play() {
    cancelWarmUp()
    player?.play()
  }

  @objc public func pause() {
    if isWarmingUp {
      finishWarmUp()
    } else {
      player?.pause()
    }
  }

  @objc public func seek(to time: Double) {
    player?.seek(to: time)
  }

  @objc public func seek(by offset: Double) {
    guard let player else {
      return
    }
    // The SDK counts from AVPlayer's time, which reads 0 for a moment around a seek or a
    // quality switch: the step back would go to the start. The last known position fills in.
    let base = player.currentTime > 0 ? player.currentTime : lastKnownTime
    player.seek(to: max(0, base + offset))
  }

  @objc public func enterFullscreen() {
    guard canPresentFullscreen else {
      emitFullscreenUnsupported()
      return
    }
    player?.enterFullscreen()
  }

  @objc public func exitFullscreen() {
    player?.exitFullscreen()
  }

  /// Stops playback and drops the player. Called when the component is removed.
  @objc public func destroy() {
    keepScreenOn = false
    updateKeepScreenOn()
    releasePlayer()
    applied = AppliedProps()
    isLayoutApplied = false
  }

  // MARK: - Player

  private func createPlayer() {
    releasePlayer()

    applied = AppliedProps()
    applied.key = playerKey

    guard !videoId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
      return
    }

    KinescopeSDKConfigurator.apply(referer: referer)

    var localURL: URL?
    if offline {
      localURL = KinescopeModuleImpl.localPlaybackURL(for: videoId)
      if localURL == nil {
        emit("onError", ["message": "The video is not downloaded", "code": "NOT_DOWNLOADED"])
        return
      }
    }

    let config = KinescopePlayerConfig(
      videoId: videoId,
      looped: repeatVideo,
      localPlaybackURL: localURL,
      drmAuthToken: drmAuthToken.isEmpty ? nil : drmAuthToken,
      externalId: externalId.isEmpty ? nil : externalId,
      doNotTrack: doNotTrack,
      autopause: autopause,
      allowsBackgroundPlayback: playInBackground,
      startTime: startTime >= 0 ? startTime : nil,
      background: background,
      autofocus: autofocus
    )
    let player = KinescopeVideoPlayer(config: config)
    player.setDelegate(delegate: self)
    pictureInPictureObserver.onChange = { [weak self] active in
      self?.emit("onPictureInPictureChange", ["isActive": active])
    }
    player.pipDelegate = pictureInPictureObserver
    for button in customButtons {
      guard let id = button["id"] as? String, !id.isEmpty,
            let image = Self.image(named: button["iosIcon"] as? String) else {
        continue
      }
      player.addCustomPlayerOption(with: id, and: image)
    }
    player.disableOptions(disabledOptions())
    self.player = player

    isLayoutApplied = false
    applyLayoutIfNeeded()
    player.attach(view: playerView)

    applied.repeatVideo = repeatVideo
    emit("onLoadStart")
    applyRuntimeProps(startingPlayback: true)
    reportDrmInSimulatorIfNeeded()
  }

  /// FairPlay does not work in the iOS Simulator: the SDK keeps its spinner forever without
  /// an error, so a protected video gets an explicit one.
  private func reportDrmInSimulatorIfNeeded() {
    #if targetEnvironment(simulator)
    guard !offline, let inspector = Kinescope.shared.inspector else {
      return
    }
    let videoId = self.videoId
    inspector.video(id: videoId,
                    drmAuthToken: drmAuthToken.isEmpty ? nil : drmAuthToken,
                    onSuccess: { [weak self] video in
                      DispatchQueue.main.async {
                        guard let self, self.videoId == videoId, video.drm != nil else {
                          return
                        }
                        self.emit("onError", [
                          "message": "FairPlay DRM does not work in the iOS Simulator. Use a device.",
                          "code": "DRM_NOT_SUPPORTED",
                        ])
                      }
                    },
                    onError: { _ in })
    #endif
  }

  private func releasePlayer() {
    guard let player else {
      return
    }
    // A new video or a removed view: the old player stops without a delegate left to say so.
    setPlaying(false)
    if player.isFullscreen {
      player.exitFullscreen()
    }
    player.isNowPlayingEnabled = false
    player.pause()
    player.stop()
    player.detach(view: playerView)
    self.player = nil
    didEmitLoad = false
    isVideoLoaded = false
    isWarmingUp = false
    ignoresNextSeekEvent = false
    isPlaying = false
    isBuffering = false
    playableDuration = 0
    presentationSize = .zero
    lastKnownTime = 0
    lastQuality = nil
  }

  private func disabledOptions() -> [KinescopePlayerOption] {
    KinescopeMappings.disabledOptions(showFullscreenButton: showFullscreenButton,
                                      canPresentFullscreen: canPresentFullscreen,
                                      pictureInPicture: pictureInPicture,
                                      showSettingsButton: showSettingsButton,
                                      showChaptersButton: showChaptersButton,
                                      showSubtitlesButton: showSubtitlesButton,
                                      showAttachments: showAttachments,
                                      airPlay: airPlay)
  }

  /// A new layout rebuilds the player view: an image that loads later counts only when it is
  /// shown, so an unused one does not rebuild it during playback.
  private var layoutKey: [AnyHashable] {
    [controls, pictureInPicture, accentColor, showHeader, transparent, showDefaultPoster,
     resizeMode, showSeekBar, showDuration, showPlayPauseButton, fullscreenOnRotate,
     showLiveAwaitingCover,
     showDefaultPoster ? defaultPosterImage.map(ObjectIdentifier.init) : nil,
     showLiveAwaitingCover ? liveAwaitingCoverImage.map(ObjectIdentifier.init) : nil]
  }

  private func applyLayoutIfNeeded() {
    playerView.showsPlaybackRateSetting = showPlaybackRate
    playerView.keyboardShortcutsEnabled = keyboardShortcuts

    guard !isLayoutApplied || applied.layout != layoutKey else {
      return
    }
    isLayoutApplied = true
    applied.layout = layoutKey
    playerView.setLayout(with: makeLayout())

    // A new layout builds a new picture layer, so the player has to attach again.
    if let player, !player.isFullscreen {
      player.attach(view: playerView)
    }
  }

  private func makeLayout() -> KinescopePlayerViewConfiguration {
    var builder = KinescopePlayerViewConfiguration.builder()
      .setGravity(gravity)
      .setPictureInPicture(pictureInPicture)
      .setFullscreenOnRotate(fullscreenOnRotate && canPresentFullscreen)
      .setShowsDefaultPoster(showDefaultPoster)
      .setDefaultPoster(defaultPosterImage)
      // An empty image in place of the built-in cover: the SDK has no switch for it.
      .setLiveAwaitingCover(showLiveAwaitingCover ? liveAwaitingCoverImage : UIImage())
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
    builder = builder
      .setOverlay(overlay.build())
      .setControlPanel(controlPanel)
    return builder.build()
  }

  private var gravity: AVLayerVideoGravity {
    KinescopeMappings.gravity(resizeMode)
  }

  private func applyRuntimeProps(startingPlayback: Bool = false) {
    guard let player else {
      return
    }

    player.externalId = externalId.isEmpty ? nil : externalId
    if !isWarmingUp {
      player.doNotTrack = doNotTrack
      player.autopause = autopause
    }
    player.allowsBackgroundPlayback = playInBackground
    player.startTime = startTime >= 0 ? startTime : nil
    if player.isNowPlayingEnabled != nowPlaying {
      player.isNowPlayingEnabled = nowPlaying
    }

    if applied.muted != muted || applied.volume != volume {
      applied.muted = muted
      applied.volume = volume
      if !isWarmingUp {
        player.setVolume(muted ? 0 : volume)
      }
    }
    if applied.rate != rate {
      applied.rate = rate
      if rate > 0 {
        player.setSpeed(rate)
      }
    }
    if applied.repeatVideo != repeatVideo {
      applied.repeatVideo = repeatVideo
      player.setLoop(enabled: repeatVideo)
    }
    if applied.maxVideoHeight != maxVideoHeight {
      applied.maxVideoHeight = maxVideoHeight
      // 0 lifts the limit for the next load; the SDK cannot lift it from the video already loaded.
      player.setMaximumVideoHeight(CGFloat(max(maxVideoHeight, 0)))
    }
    applyPlaylistIfNeeded()
    if isVideoLoaded {
      applyQualityIfNeeded()
      applyAudioTrackIfNeeded()
    }
    if applied.textTrack != textTrack {
      applied.textTrack = textTrack
      switch textTrack {
      case "":
        break
      case "off":
        player.disableSubtitles()
      default:
        player.enableSubtitles(textTrack)
      }
    }
    if applied.paused != paused {
      applied.paused = paused
      if !paused {
        cancelWarmUp()
        player.play()
      } else if startingPlayback {
        if !background {
          prepareWithoutPlaying(player)
        }
      } else {
        player.pause()
      }
    }
  }

  private func applyPlaylistIfNeeded() {
    guard let player else {
      return
    }
    let items = playlist.compactMap { item -> KinescopePlaylistItem? in
      guard let id = item["id"] as? String, !id.isEmpty else {
        return nil
      }
      let duration = item["duration"] as? Double ?? 0
      let poster = item["posterUrl"] as? String ?? ""
      let share = item["shareUrl"] as? String ?? ""
      return KinescopePlaylistItem(id: id,
                                   title: item["title"] as? String ?? "",
                                   durationSeconds: duration > 0 ? duration : nil,
                                   posterUrl: poster.isEmpty ? nil : poster,
                                   shareUrl: share.isEmpty ? nil : share)
    }
    let key = items.map { "\($0.id)|\($0.title)" } + [playlistItemId]
    guard applied.playlist != key else {
      return
    }
    applied.playlist = key
    player.setPlaylist(items, currentItemId: playlistItemId.isEmpty ? nil : playlistItemId)
  }

  /// Loads a paused video up to its first frame, like the "warm start" of the SDK example.
  /// The iOS player loads only on `play()`, and a paused load keeps its spinner on, so the
  /// video plays muted until the picture moves and then pauses at the start position.
  /// With `preload="none"` nothing loads: the view shows the poster and the play button.
  private func prepareWithoutPlaying(_ player: KinescopeVideoPlayer) {
    guard preload != "none" else {
      return
    }
    isWarmingUp = true
    // For the SDK the warm-up is real playback: keep it from pausing other players
    // (`autopause`) and from sending play and pause analytics.
    player.autopause = false
    player.doNotTrack = true
    player.setVolume(0)
    player.play()
  }

  private func endWarmUp(_ player: KinescopeVideoPlayer) {
    isWarmingUp = false
    player.setVolume(muted ? 0 : volume)
    player.doNotTrack = doNotTrack
    player.autopause = autopause
  }

  private func finishWarmUp() {
    guard isWarmingUp, let player else {
      return
    }
    player.pause()
    ignoresNextSeekEvent = true
    player.seek(to: startTime >= 0 ? startTime : 0)
    endWarmUp(player)
    emitLoadIfNeeded()
  }

  /// The viewer or the app started playback while the paused video was warming up.
  private func cancelWarmUp() {
    guard isWarmingUp, let player else {
      return
    }
    endWarmUp(player)
    setPlaying(player.isPlaying)
  }

  private func applyQualityIfNeeded() {
    guard let player, applied.quality != quality else {
      return
    }
    applied.quality = quality
    let name = KinescopeMappings.quality(quality)
    if name != player.selectedQuality {
      player.selectQuality(named: name)
    }
  }

  private func applyAudioTrackIfNeeded() {
    guard let player, applied.audioTrack != audioTrack else {
      return
    }
    applied.audioTrack = audioTrack
    if audioTrack >= 0, audioTrack < player.audioTracks.count {
      player.selectAudioTrack(at: audioTrack)
    }
  }

  /// A portrait-only app terminates when the SDK opens fullscreen for a landscape video,
  /// unless the app delegate uses `KinescopeVideoOrientation`.
  private var canPresentFullscreen: Bool {
    KinescopeVideoOrientation.canPresentLandscape(in: window)
  }

  private func emitFullscreenUnsupported() {
    emit("onError", [
      "message": "Fullscreen needs landscape: return KinescopeVideoOrientation.supportedInterfaceOrientations(for:default:) "
        + "from application(_:supportedInterfaceOrientationsFor:) in the AppDelegate",
      "code": "FULLSCREEN_UNSUPPORTED",
    ])
  }

  private static func image(named name: String?) -> UIImage? {
    guard let name, !name.isEmpty else {
      return nil
    }
    return UIImage(named: name) ?? UIImage(systemName: name)
  }

  // MARK: - Events

  private func emit(_ event: String, _ payload: [String: Any] = [:]) {
    delegate?.kinescopeVideoView(self, didEmit: event, payload: payload)
  }

  private func emitLoadIfNeeded() {
    guard let player, !didEmitLoad else {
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

  private func emitProgress(_ time: TimeInterval, force: Bool = false) {
    guard let player else {
      return
    }
    lastKnownTime = time
    let now = CACurrentMediaTime()
    let interval = max(progressUpdateInterval, 16) / 1000
    guard force || now - lastProgressEmit >= interval else {
      return
    }
    lastProgressEmit = now
    emit("onProgress", [
      "currentTime": time,
      "playableDuration": playableDuration,
      "seekableDuration": player.duration ?? 0,
    ])
  }

  private func setPlaying(_ playing: Bool) {
    guard isPlaying != playing else {
      return
    }
    isPlaying = playing
    emit("onPlaybackStateChanged", ["isPlaying": playing])
  }

  private func setBuffering(_ buffering: Bool) {
    guard isBuffering != buffering else {
      return
    }
    isBuffering = buffering
    emit("onBuffer", ["isBuffering": buffering])
  }

  private func emitQuality(_ quality: String) {
    guard quality != lastQuality else {
      return
    }
    lastQuality = quality
    emit("onQualityChange", ["quality": quality])
  }

  private func emitError(_ error: Error?, code: String, fallback: String) {
    emit("onError", [
      "message": error?.localizedDescription ?? fallback,
      "code": code,
    ])
  }
}

// MARK: - KinescopeVideoPlayerDelegate

extension KinescopeVideoViewImpl: KinescopeVideoPlayerDelegate {

  public func playerDidLoadVideo(error: Error?) {
    if let error {
      cancelWarmUp()
      emitError(error, code: "LOAD_FAILED", fallback: "Video failed to load")
      return
    }
    isVideoLoaded = true
    applyQualityIfNeeded()
    applyAudioTrackIfNeeded()
    player?.setPreload(preload)
  }

  public func player(changedItemStatusTo status: AVPlayerItem.Status) {
    switch status {
    case .readyToPlay:
      player?.setPreload(preload)
      applyAudioTrackIfNeeded()
      if !isWarmingUp {
        emitLoadIfNeeded()
      }
    case .failed:
      emitError(nil, code: "PLAYBACK_FAILED", fallback: "Playback failed")
    default:
      break
    }
  }

  public func player(changedTimeControlStatusTo status: AVPlayer.TimeControlStatus) {
    guard !isWarmingUp else {
      return
    }
    switch status {
    case .playing:
      setBuffering(false)
      setPlaying(true)
      emitLoadIfNeeded()
    case .waitingToPlayAtSpecifiedRate:
      setBuffering(true)
    case .paused:
      setBuffering(false)
      setPlaying(false)
    @unknown default:
      break
    }
  }

  public func player(changedPresentationSizeTo size: CGSize) {
    presentationSize = size
    // The SDK reports a quality only when it is picked; the picture size also follows `auto`.
    guard let player, size.height > 0 else {
      return
    }
    emitQuality(KinescopeMappings.qualityName(width: Int(size.width),
                                              height: Int(size.height),
                                              names: player.availableQualities))
  }

  public func player(playbackPositionMovedTo time: TimeInterval) {
    if isWarmingUp {
      // The SDK reveals the picture once the time moves by 0.12 s.
      if time - max(startTime, 0) >= 0.2 {
        finishWarmUp()
      }
      return
    }
    emitProgress(time)
  }

  public func player(playbackBufferMovedTo time: TimeInterval) {
    playableDuration = time
  }

  public func player(didSeekTo time: TimeInterval) {
    if ignoresNextSeekEvent {
      ignoresNextSeekEvent = false
      return
    }
    emit("onSeek", ["currentTime": time, "seekTime": time])
    emitProgress(time, force: true)
  }

  public func player(changedQualityTo quality: String) {
    // `auto` and `audio` are choices, not renditions: the picture size reports those.
    guard quality.lowercased() != "auto" else {
      return
    }
    emitQuality(quality)
  }

  public func player(didSelectCustomOptionWith optionId: AnyHashable, anchoredAt view: UIView) {
    emit("onCustomButtonPress", ["id": "\(optionId.base)"])
  }

  public func player(didSelectPlaylistItem item: KinescopePlaylistItem) {
    emit("onPlaylistItemSelect", ["id": item.id])
  }

  public func playerDidFinishPlaying() {
    // A looped video plays on, as on Android.
    guard !repeatVideo else {
      return
    }
    emit("onEnd")
  }

  public func playerDidStall() {
    emitError(nil, code: "PLAYBACK_STALLED", fallback: "Playback stalled")
  }

  public func playerDidEnterFullscreen() {
    emit("onFullscreenChange", ["isFullscreen": true])
  }

  public func playerDidExitFullscreen() {
    emit("onFullscreenChange", ["isFullscreen": false])
  }
}

// MARK: - Picture in Picture

/// Kept out of the Objective-C interface of the view, which does not import AVKit.
private final class PictureInPictureObserver: NSObject, AVPictureInPictureControllerDelegate {
  var onChange: ((Bool) -> Void)?

  func pictureInPictureControllerDidStartPictureInPicture(_ controller: AVPictureInPictureController) {
    onChange?(true)
  }

  func pictureInPictureControllerDidStopPictureInPicture(_ controller: AVPictureInPictureController) {
    onChange?(false)
  }
}

/// Keeps the screen on while at least one player with `keepScreenOn` is in a window, and puts
/// back the app's own `isIdleTimerDisabled` when the last one goes.
private enum KinescopeScreenAwake {
  private static var holders = 0
  private static var appValue = false

  static func acquire() {
    if holders == 0 {
      appValue = UIApplication.shared.isIdleTimerDisabled
      UIApplication.shared.isIdleTimerDisabled = true
    }
    holders += 1
  }

  static func release() {
    guard holders > 0 else {
      return
    }
    holders -= 1
    if holders == 0 {
      UIApplication.shared.isIdleTimerDisabled = appValue
    }
  }
}
