package io.kinescope.reactnative

import com.facebook.react.bridge.ReadableArray
import com.facebook.react.module.annotations.ReactModule
import com.facebook.react.uimanager.SimpleViewManager
import com.facebook.react.uimanager.ThemedReactContext
import com.facebook.react.uimanager.ViewManagerDelegate
import com.facebook.react.uimanager.annotations.ReactProp
import com.facebook.react.viewmanagers.KinescopeVideoViewManagerDelegate
import com.facebook.react.viewmanagers.KinescopeVideoViewManagerInterface

@ReactModule(name = KinescopeVideoViewManager.NAME)
class KinescopeVideoViewManager :
  SimpleViewManager<KinescopeVideoView>(),
  KinescopeVideoViewManagerInterface<KinescopeVideoView> {

  private val delegate = KinescopeVideoViewManagerDelegate(this)

  override fun getDelegate(): ViewManagerDelegate<KinescopeVideoView> = delegate

  override fun getName(): String = NAME

  override fun createViewInstance(context: ThemedReactContext): KinescopeVideoView =
    KinescopeVideoView(context)

  override fun onAfterUpdateTransaction(view: KinescopeVideoView) {
    super.onAfterUpdateTransaction(view)
    view.commitChanges()
  }

  override fun onDropViewInstance(view: KinescopeVideoView) {
    view.destroy()
    super.onDropViewInstance(view)
  }

  override fun getExportedCustomDirectEventTypeConstants(): MutableMap<String, Any> {
    val constants = super.getExportedCustomDirectEventTypeConstants() ?: mutableMapOf()
    KinescopeVideoEvent.ALL.forEach { name ->
      constants[name] = mapOf("registrationName" to KinescopeVideoEvent.registrationName(name))
    }
    return constants
  }

  override fun receiveCommand(view: KinescopeVideoView, commandId: String, args: ReadableArray?) {
    delegate.receiveCommand(view, commandId, args)
  }

  // region Props

  @ReactProp(name = "videoId")
  override fun setVideoId(view: KinescopeVideoView, value: String?) {
    view.props.videoId = value.orEmpty()
  }

  @ReactProp(name = "drmAuthToken")
  override fun setDrmAuthToken(view: KinescopeVideoView, value: String?) {
    view.props.drmAuthToken = value.orEmpty()
  }

  @ReactProp(name = "referer")
  override fun setReferer(view: KinescopeVideoView, value: String?) {
    view.props.referer = value.orEmpty()
  }

  @ReactProp(name = "externalId")
  override fun setExternalId(view: KinescopeVideoView, value: String?) {
    view.props.externalId = value.orEmpty()
  }

  @ReactProp(name = "paused", defaultBoolean = true)
  override fun setPaused(view: KinescopeVideoView, value: Boolean) {
    view.props.paused = value
  }

  @ReactProp(name = "muted")
  override fun setMuted(view: KinescopeVideoView, value: Boolean) {
    view.props.muted = value
  }

  @ReactProp(name = "volume", defaultFloat = 1f)
  override fun setVolume(view: KinescopeVideoView, value: Float) {
    view.props.volume = value
  }

  @ReactProp(name = "rate", defaultFloat = 1f)
  override fun setRate(view: KinescopeVideoView, value: Float) {
    view.props.rate = value
  }

  @ReactProp(name = "repeat")
  override fun setRepeat(view: KinescopeVideoView, value: Boolean) {
    view.props.repeat = value
  }

  @ReactProp(name = "quality")
  override fun setQuality(view: KinescopeVideoView, value: String?) {
    view.props.quality = value ?: "auto"
  }

  @ReactProp(name = "textTrack")
  override fun setTextTrack(view: KinescopeVideoView, value: String?) {
    view.props.textTrack = value.orEmpty()
  }

  @ReactProp(name = "startTime", defaultDouble = -1.0)
  override fun setStartTime(view: KinescopeVideoView, value: Double) {
    view.props.startTime = value
  }

  @ReactProp(name = "preload")
  override fun setPreload(view: KinescopeVideoView, value: String?) {
    view.props.preload = value ?: "metadata"
  }

  @ReactProp(name = "controls", defaultBoolean = true)
  override fun setControls(view: KinescopeVideoView, value: Boolean) {
    view.props.controls = value
  }

  @ReactProp(name = "showFullscreenButton", defaultBoolean = true)
  override fun setShowFullscreenButton(view: KinescopeVideoView, value: Boolean) {
    view.props.showFullscreenButton = value
  }

  @ReactProp(name = "pictureInPicture", defaultBoolean = true)
  override fun setPictureInPicture(view: KinescopeVideoView, value: Boolean) {
    view.props.pictureInPicture = value
  }

  @ReactProp(name = "accentColor", customType = "Color")
  override fun setAccentColor(view: KinescopeVideoView, value: Int?) {
    view.props.accentColor = value
  }

  @ReactProp(name = "doNotTrack")
  override fun setDoNotTrack(view: KinescopeVideoView, value: Boolean) {
    view.props.doNotTrack = value
  }

  @ReactProp(name = "autopause")
  override fun setAutopause(view: KinescopeVideoView, value: Boolean) {
    view.props.autopause = value
  }

  @ReactProp(name = "playInBackground")
  override fun setPlayInBackground(view: KinescopeVideoView, value: Boolean) {
    view.props.playInBackground = value
  }

  @ReactProp(name = "progressUpdateInterval", defaultDouble = 250.0)
  override fun setProgressUpdateInterval(view: KinescopeVideoView, value: Double) {
    view.props.progressUpdateInterval = value
  }


  @ReactProp(name = "offline")
  override fun setOffline(view: KinescopeVideoView, value: Boolean) {
    view.props.offline = value
  }

  @ReactProp(name = "background")
  override fun setBackground(view: KinescopeVideoView, value: Boolean) {
    view.props.background = value
  }

  @ReactProp(name = "autofocus")
  override fun setAutofocus(view: KinescopeVideoView, value: Boolean) {
    view.props.autofocus = value
  }

  @ReactProp(name = "showHeader", defaultBoolean = true)
  override fun setShowHeader(view: KinescopeVideoView, value: Boolean) {
    view.props.showHeader = value
  }

  @ReactProp(name = "transparent")
  override fun setTransparent(view: KinescopeVideoView, value: Boolean) {
    view.props.transparent = value
  }

  @ReactProp(name = "showDefaultPoster", defaultBoolean = true)
  override fun setShowDefaultPoster(view: KinescopeVideoView, value: Boolean) {
    view.props.showDefaultPoster = value
  }

  @ReactProp(name = "showPlaybackRate", defaultBoolean = true)
  override fun setShowPlaybackRate(view: KinescopeVideoView, value: Boolean) {
    view.props.showPlaybackRate = value
  }

  @ReactProp(name = "showChaptersButton", defaultBoolean = true)
  override fun setShowChaptersButton(view: KinescopeVideoView, value: Boolean) {
    view.props.showChaptersButton = value
  }

  @ReactProp(name = "showAttachments", defaultBoolean = true)
  override fun setShowAttachments(view: KinescopeVideoView, value: Boolean) {
    view.props.showAttachments = value
  }

  @ReactProp(name = "fullscreenOnRotate")
  override fun setFullscreenOnRotate(view: KinescopeVideoView, value: Boolean) {
    view.props.fullscreenOnRotate = value
  }

  @ReactProp(name = "videoScale", defaultBoolean = true)
  override fun setVideoScale(view: KinescopeVideoView, value: Boolean) {
    view.props.videoScale = value
  }

  @ReactProp(name = "cast")
  override fun setCast(view: KinescopeVideoView, value: Boolean) {
    view.props.cast = value
  }

  /** iOS only. */
  @ReactProp(name = "resizeMode")
  override fun setResizeMode(view: KinescopeVideoView, value: String?) = Unit

  @ReactProp(name = "showSettingsButton", defaultBoolean = true)
  override fun setShowSettingsButton(view: KinescopeVideoView, value: Boolean) {
    view.props.showSettingsButton = value
  }

  @ReactProp(name = "showSeekBar", defaultBoolean = true)
  override fun setShowSeekBar(view: KinescopeVideoView, value: Boolean) {
    view.props.showSeekBar = value
  }

  @ReactProp(name = "showDuration", defaultBoolean = true)
  override fun setShowDuration(view: KinescopeVideoView, value: Boolean) {
    view.props.showDuration = value
  }

  @ReactProp(name = "showPlayPauseButton", defaultBoolean = true)
  override fun setShowPlayPauseButton(view: KinescopeVideoView, value: Boolean) {
    view.props.showPlayPauseButton = value
  }

  @ReactProp(name = "showSubtitlesButton", defaultBoolean = true)
  override fun setShowSubtitlesButton(view: KinescopeVideoView, value: Boolean) {
    view.props.showSubtitlesButton = value
  }

  @ReactProp(name = "keepScreenOn")
  override fun setKeepScreenOn(view: KinescopeVideoView, value: Boolean) {
    view.props.keepScreenOn = value
  }

  @ReactProp(name = "showLiveAwaitingCover", defaultBoolean = true)
  override fun setShowLiveAwaitingCover(view: KinescopeVideoView, value: Boolean) {
    view.props.showLiveAwaitingCover = value
  }

  /** iOS only: the Android SDK takes its posters from resources only. */
  @ReactProp(name = "defaultPosterUri")
  override fun setDefaultPosterUri(view: KinescopeVideoView, value: String?) = Unit

  /** iOS only: the Android SDK takes its posters from resources only. */
  @ReactProp(name = "liveAwaitingCoverUri")
  override fun setLiveAwaitingCoverUri(view: KinescopeVideoView, value: String?) = Unit

  /** iOS only: on Android the SDK derives it from `controls`, or has no such control. */
  @ReactProp(name = "keyboardShortcuts")
  override fun setKeyboardShortcuts(view: KinescopeVideoView, value: Boolean) = Unit

  /** iOS only: on Android the SDK derives it from `controls`, or has no such control. */
  @ReactProp(name = "airPlay")
  override fun setAirPlay(view: KinescopeVideoView, value: Boolean) = Unit

  /** iOS only: on Android the SDK derives it from `controls`, or has no such control. */
  @ReactProp(name = "nowPlaying")
  override fun setNowPlaying(view: KinescopeVideoView, value: Boolean) = Unit

  @ReactProp(name = "maxVideoHeight")
  override fun setMaxVideoHeight(view: KinescopeVideoView, value: Double) {
    view.props.maxVideoHeight = value
  }

  @ReactProp(name = "audioTrack", defaultInt = -1)
  override fun setAudioTrack(view: KinescopeVideoView, value: Int) {
    view.props.audioTrack = value
  }

  @ReactProp(name = "playlist")
  override fun setPlaylist(view: KinescopeVideoView, value: ReadableArray?) {
    view.props.playlist = (0 until (value?.size() ?: 0)).mapNotNull { index ->
      val item = value?.getMap(index) ?: return@mapNotNull null
      KinescopePlaylistProp(
        id = item.getString("id").orEmpty(),
        title = item.getString("title").orEmpty(),
        duration = if (item.hasKey("duration")) item.getDouble("duration") else 0.0,
        posterUrl = item.getString("posterUrl").orEmpty(),
        shareUrl = item.getString("shareUrl").orEmpty(),
      )
    }
  }

  @ReactProp(name = "playlistItemId")
  override fun setPlaylistItemId(view: KinescopeVideoView, value: String?) {
    view.props.playlistItemId = value.orEmpty()
  }

  @ReactProp(name = "customButtons")
  override fun setCustomButtons(view: KinescopeVideoView, value: ReadableArray?) {
    view.props.customButtons = (0 until (value?.size() ?: 0)).mapNotNull { index ->
      val item = value?.getMap(index) ?: return@mapNotNull null
      KinescopeCustomButtonProp(
        id = item.getString("id").orEmpty(),
        androidIcon = item.getString("androidIcon").orEmpty(),
      )
    }
  }

  // endregion

  // region Commands

  override fun play(view: KinescopeVideoView) = view.play()

  override fun pause(view: KinescopeVideoView) = view.pause()

  override fun seek(view: KinescopeVideoView, time: Double) = view.seek(time)

  override fun seekBy(view: KinescopeVideoView, offset: Double) = view.seekBy(offset)

  override fun enterFullscreen(view: KinescopeVideoView) = view.enterFullscreen()

  override fun exitFullscreen(view: KinescopeVideoView) = view.exitFullscreen()

  // endregion

  companion object {
    const val NAME = "KinescopeVideoView"
  }
}
