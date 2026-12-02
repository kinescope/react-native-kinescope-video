package io.kinescope.reactnative

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.kinescope.sdk.models.videos.KinescopeVideo
import io.kinescope.sdk.settings.KinescopeSettingsView
import io.kinescope.sdk.view.KinescopePlayerView

/**
 * The `textTrack`, `audioTrack` and `maxVideoHeight` props. A track asked for before the tracks
 * are loaded waits for them: [request] it, then [apply] on every tracks change.
 */
@OptIn(markerClass = [UnstableApi::class])
internal class KinescopeTrackSelection {

  private var textPending = false
  private var audioPending = false

  /** The props asked for these tracks: they are selected on the next [apply] that finds them. */
  fun request(text: Boolean = true, audio: Boolean = true) {
    if (text) textPending = true
    if (audio) audioPending = true
  }

  /** A new player: nothing is waiting. */
  fun clear() {
    textPending = false
    audioPending = false
  }

  /**
   * Selects the tracks that wait and are loaded, through [view], which keeps its own choice.
   * @param video the metadata of the video, `null` for a downloaded one.
   */
  fun apply(exoPlayer: Player, video: KinescopeVideo?, props: KinescopeVideoProps, view: KinescopePlayerView) {
    if (video != null || props.offline) applyText(exoPlayer, video, props.textTrack.trim(), view)
    applyAudio(exoPlayer, props.audioTrack, view)
  }

  private fun applyText(exoPlayer: Player, video: KinescopeVideo?, wanted: String, view: KinescopePlayerView) {
    if (!textPending) return
    when (wanted) {
      "" -> textPending = false
      "off" -> {
        textPending = false
        view.disableSubtitles()
      }
      else -> {
        val language = video?.subtitles
          ?.firstOrNull { it.description == wanted || it.language.equals(wanted, ignoreCase = true) }
          ?.language ?: wanted
        // The same list and order as the subtitles menu of the SDK: text tracks without forced ones.
        val tracks = exoPlayer.currentTracks.groups
          .filter { it.type == C.TRACK_TYPE_TEXT }
          .flatMap { group ->
            (0 until group.length)
              .map { group.getTrackFormat(it) }
              .filter { it.selectionFlags and C.SELECTION_FLAG_FORCED == 0 }
          }
        val index = tracks.indexOfFirst { format ->
          format.label == wanted || format.language.equals(language, ignoreCase = true)
        }
        if (index < 0) return // Not loaded yet: retried on the next tracks change.
        textPending = false
        // The SDK keeps its own subtitle choice and re-applies it on every tracks change,
        // so the track is picked the way the settings menu picks it.
        view.selectSettingsOption(KinescopeSettingsView.Parameter.Subtitles, index)
      }
    }
  }

  private fun applyAudio(exoPlayer: Player, wanted: Int, view: KinescopePlayerView) {
    if (!audioPending) return
    if (wanted < 0) {
      audioPending = false
      return
    }
    val count = audioTrackNames(exoPlayer).size
    if (count == 0) return // Not loaded yet: retried on the next tracks change.
    audioPending = false
    if (wanted < count) {
      view.selectSettingsOption(KinescopeSettingsView.Parameter.AudioTracks, wanted)
    }
  }

  /** Selects an option the way the settings menu of the player does. */
  private fun KinescopePlayerView.selectSettingsOption(parameter: KinescopeSettingsView.Parameter, optionId: Int) {
    settingsMenu?.onOptionSelected?.invoke(parameter, optionId)
  }
}

/** Names of the audio tracks, empty when there is only one. */
internal fun audioTrackNames(exoPlayer: Player): List<String> {
  val names = exoPlayer.currentTracks.groups
    .filter { it.type == C.TRACK_TYPE_AUDIO }
    .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
    .mapIndexed { index, format -> format.label ?: format.language ?: "Track ${index + 1}" }
  return if (names.size > 1) names else emptyList()
}

/** `maxVideoHeight`: no rendition above this height; `0` lifts the limit. */
internal fun Player.limitVideoHeight(maxHeight: Double) {
  val builder = trackSelectionParameters.buildUpon()
  if (maxHeight > 0) {
    builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight.toInt())
  } else {
    builder.clearVideoSizeConstraints()
  }
  trackSelectionParameters = builder.build()
}
