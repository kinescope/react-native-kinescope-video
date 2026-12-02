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
  private var player: KinescopeVideoPlayer?
  private var applied = AppliedProps()
  private var isVideoLoaded = false
  private var ignoresNextSeekEvent = false

  private lazy var events = KinescopeVideoEvents { [weak self] event, payload in
    guard let self else {
      return
    }
    self.delegate?.kinescopeVideoView(self, didEmit: event, payload: payload)
  }
  private let images = KinescopeLayoutImages()
  /// A paused player plays muted until the first frame.
  private let warmStart = KinescopeWarmStart()
  private let screenAwake = KinescopeScreenAwake()
  private let pictureInPictureObserver = KinescopePictureInPictureObserver()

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
    var rate: Float?
    var repeatVideo: Bool?
    var quality: String?
    var textTrack: String?
    var layout: KinescopePlayerLayout?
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
    images.onLoad = { [weak self] in
      self?.applyLayoutIfNeeded()
    }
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
    images.load(defaultPosterUri: defaultPosterUri, liveAwaitingCoverUri: liveAwaitingCoverUri)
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

  /// `keepScreenOn`: the screen stays on while the player is in a window, paused too.
  /// AVPlayer keeps it on by itself only while the video plays.
  private func updateKeepScreenOn() {
    screenAwake.hold(keepScreenOn && window != nil)
  }

  // MARK: - Commands

  @objc public func play() {
    cancelWarmStart()
    player?.play()
  }

  @objc public func pause() {
    if warmStart.isRunning {
      finishWarmStart()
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
    let base = player.currentTime > 0 ? player.currentTime : events.lastKnownTime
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
        events.emit("onError", ["message": "The video is not downloaded", "code": "NOT_DOWNLOADED"])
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
      self?.events.emit("onPictureInPictureChange", ["isActive": active])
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

    applyLayoutIfNeeded()
    player.attach(view: playerView)

    applied.repeatVideo = repeatVideo
    events.emit("onLoadStart")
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
                        self.events.emit("onError", [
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
    events.setPlaying(false)
    if player.isFullscreen {
      player.exitFullscreen()
    }
    player.isNowPlayingEnabled = false
    player.pause()
    player.stop()
    player.detach(view: playerView)
    self.player = nil
    isVideoLoaded = false
    _ = warmStart.cancel()
    ignoresNextSeekEvent = false
    events.reset()
  }

  private func disabledOptions() -> [KinescopePlayerOption] {
    Self.hiddenOptions(showFullscreenButton: showFullscreenButton,
                                      canPresentFullscreen: canPresentFullscreen,
                                      pictureInPicture: pictureInPicture,
                                      showSettingsButton: showSettingsButton,
                                      showChaptersButton: showChaptersButton,
                                      showSubtitlesButton: showSubtitlesButton,
                                      showAttachments: showAttachments,
                                      airPlay: airPlay)
  }

  private var layout: KinescopePlayerLayout {
    KinescopePlayerLayout(controls: controls,
                          pictureInPicture: pictureInPicture,
                          accentColor: accentColor,
                          showHeader: showHeader,
                          transparent: transparent,
                          showDefaultPoster: showDefaultPoster,
                          resizeMode: resizeMode,
                          showSeekBar: showSeekBar,
                          showDuration: showDuration,
                          showPlayPauseButton: showPlayPauseButton,
                          fullscreenOnRotate: fullscreenOnRotate && canPresentFullscreen,
                          showLiveAwaitingCover: showLiveAwaitingCover,
                          defaultPoster: images.defaultPoster,
                          liveAwaitingCover: images.liveAwaitingCover)
  }

  private func applyLayoutIfNeeded() {
    playerView.showsPlaybackRateSetting = showPlaybackRate
    playerView.keyboardShortcutsEnabled = keyboardShortcuts

    let layout = layout
    guard applied.layout != layout else {
      return
    }
    applied.layout = layout
    playerView.setLayout(with: layout.configuration())

    // A new layout builds a new picture layer, so the player has to attach again.
    if let player, !player.isFullscreen {
      player.attach(view: playerView)
    }
  }

  private func applyRuntimeProps(startingPlayback: Bool = false) {
    guard let player else {
      return
    }

    player.externalId = externalId.isEmpty ? nil : externalId
    applyPlaybackSettings(player)
    player.allowsBackgroundPlayback = playInBackground
    player.startTime = startTime >= 0 ? startTime : nil
    if player.isNowPlayingEnabled != nowPlaying {
      player.isNowPlayingEnabled = nowPlaying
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
        cancelWarmStart()
        player.play()
      } else if startingPlayback {
        if !background {
          warmStart.begin(player, preload: preload)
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

  /// Volume, analytics and `autopause` of the props. The warm start holds them while it runs.
  private func applyPlaybackSettings(_ player: KinescopeVideoPlayer) {
    guard !warmStart.isRunning else {
      return
    }
    player.setVolume(muted ? 0 : volume)
    player.doNotTrack = doNotTrack
    player.autopause = autopause
  }

  /// The first frame is there, or the app paused: the video waits at its start position.
  private func finishWarmStart() {
    guard let player, warmStart.isRunning else {
      return
    }
    ignoresNextSeekEvent = true
    warmStart.finish(player, at: max(startTime, 0))
    applyPlaybackSettings(player)
    events.loadIfNeeded(player)
  }

  /// The viewer or the app started playback while the paused video was warming up.
  private func cancelWarmStart() {
    guard let player, warmStart.cancel() else {
      return
    }
    applyPlaybackSettings(player)
    events.setPlaying(player.isPlaying)
  }

  private func applyQualityIfNeeded() {
    guard let player, applied.quality != quality else {
      return
    }
    applied.quality = quality
    let name = Self.selectableQuality(quality)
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
    events.emit("onError", [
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
}

// MARK: - KinescopeVideoPlayerDelegate

extension KinescopeVideoViewImpl: KinescopeVideoPlayerDelegate {

  public func playerDidLoadVideo(error: Error?) {
    if let error {
      cancelWarmStart()
      events.error(error, code: "LOAD_FAILED", fallback: "Video failed to load")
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
      if let player, !warmStart.isRunning {
        events.loadIfNeeded(player)
      }
    case .failed:
      events.error(nil, code: "PLAYBACK_FAILED", fallback: "Playback failed")
    default:
      break
    }
  }

  public func player(changedTimeControlStatusTo status: AVPlayer.TimeControlStatus) {
    // The playback of a warm start is not the viewer's: JS does not hear of it.
    guard !warmStart.isRunning else {
      return
    }
    switch status {
    case .playing:
      events.setBuffering(false)
      events.setPlaying(true)
      if let player {
        events.loadIfNeeded(player)
      }
    case .waitingToPlayAtSpecifiedRate:
      events.setBuffering(true)
    case .paused:
      events.setBuffering(false)
      events.setPlaying(false)
    @unknown default:
      break
    }
  }

  public func player(changedPresentationSizeTo size: CGSize) {
    events.presentationSize = size
    // The SDK reports a quality only when it is picked; the picture size also follows `auto`.
    guard let player, size.height > 0 else {
      return
    }
    events.quality(KinescopeVideoEvents.renditionName(width: Int(size.width),
                                                      height: Int(size.height),
                                                      names: player.availableQualities))
  }

  public func player(playbackPositionMovedTo time: TimeInterval) {
    if warmStart.isRunning {
      if warmStart.isPastFirstFrame(time, start: max(startTime, 0)) {
        finishWarmStart()
      }
      return
    }
    if let player {
      events.progress(time, of: player, intervalMs: progressUpdateInterval)
    }
  }

  public func player(playbackBufferMovedTo time: TimeInterval) {
    events.playableDuration = time
  }

  public func player(didSeekTo time: TimeInterval) {
    if ignoresNextSeekEvent {
      ignoresNextSeekEvent = false
      return
    }
    events.emit("onSeek", ["currentTime": time, "seekTime": time])
    if let player {
      events.progress(time, of: player, intervalMs: progressUpdateInterval, force: true)
    }
  }

  public func player(changedQualityTo quality: String) {
    // `auto` and `audio` are choices, not renditions: the picture size reports those.
    guard quality.lowercased() != "auto" else {
      return
    }
    events.quality(quality)
  }

  public func player(didSelectCustomOptionWith optionId: AnyHashable, anchoredAt view: UIView) {
    events.emit("onCustomButtonPress", ["id": "\(optionId.base)"])
  }

  public func player(didSelectPlaylistItem item: KinescopePlaylistItem) {
    events.emit("onPlaylistItemSelect", ["id": item.id])
  }

  public func playerDidFinishPlaying() {
    // A looped video plays on, as on Android.
    guard !repeatVideo else {
      return
    }
    events.emit("onEnd")
  }

  public func playerDidStall() {
    events.error(nil, code: "PLAYBACK_STALLED", fallback: "Playback stalled")
  }

  public func playerDidEnterFullscreen() {
    events.emit("onFullscreenChange", ["isFullscreen": true])
  }

  public func playerDidExitFullscreen() {
    events.emit("onFullscreenChange", ["isFullscreen": false])
  }
}

// MARK: - Mappings of the props

extension KinescopeVideoViewImpl {

  /// `quality` prop → a name `KinescopeVideoPlayer.selectQuality(named:)` reads right:
  /// `auto`, `audio` or `720p`. The SDK joins every digit of the name, so `1080p60` would be 108060.
  static func selectableQuality(_ raw: String) -> String {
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

  /// Buttons of the player chrome to hide for the props.
  static func hiddenOptions(showFullscreenButton: Bool,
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
}
