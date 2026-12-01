package io.kinescope.reactnative

import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.events.Event

internal class KinescopeVideoEvent(
  surfaceId: Int,
  viewId: Int,
  private val name: String,
  private val data: WritableMap,
) : Event<KinescopeVideoEvent>(surfaceId, viewId) {

  override fun getEventName(): String = name

  override fun getEventData(): WritableMap = data

  // Progress events of one view may be merged: only the latest position matters.
  override fun canCoalesce(): Boolean = name == EVENT_PROGRESS

  companion object {
    const val EVENT_LOAD_START = "topLoadStart"
    const val EVENT_LOAD = "topLoad"
    const val EVENT_PROGRESS = "topProgress"
    const val EVENT_SEEK = "topSeek"
    const val EVENT_END = "topEnd"
    const val EVENT_ERROR = "topError"
    const val EVENT_BUFFER = "topBuffer"
    const val EVENT_PLAYBACK_STATE = "topPlaybackStateChanged"
    const val EVENT_QUALITY = "topQualityChange"
    const val EVENT_FULLSCREEN = "topFullscreenChange"
    const val EVENT_PLAYLIST_ITEM_SELECT = "topPlaylistItemSelect"
    const val EVENT_CUSTOM_BUTTON_PRESS = "topCustomButtonPress"
    const val EVENT_ATTACHMENT_PRESS = "topAttachmentPress"
    const val EVENT_PICTURE_IN_PICTURE = "topPictureInPictureChange"

    val ALL = listOf(
      EVENT_LOAD_START,
      EVENT_LOAD,
      EVENT_PROGRESS,
      EVENT_SEEK,
      EVENT_END,
      EVENT_ERROR,
      EVENT_BUFFER,
      EVENT_PLAYBACK_STATE,
      EVENT_QUALITY,
      EVENT_FULLSCREEN,
      EVENT_PLAYLIST_ITEM_SELECT,
      EVENT_CUSTOM_BUTTON_PRESS,
      EVENT_ATTACHMENT_PRESS,
      EVENT_PICTURE_IN_PICTURE,
    )

    /** `topLoadStart` → `onLoadStart` */
    fun registrationName(eventName: String): String = "on" + eventName.removePrefix("top")
  }
}
