[![License](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)

<h1 align="center">React Native Kinescope Player</h1>

[Kinescope](https://kinescope.io/) video for React Native, built on the native Kinescope SDKs:

- iOS: [ios-kinescope-player](https://github.com/kinescope/ios-kinescope-player) `1.0.6`
- Android: [kotlin-kinescope-player](https://github.com/kinescope/kotlin-kinescope-player) `0.1.23`

What the package gives:

- **`<KinescopeVideo />`**: the Kinescope player UI (settings, quality, speed, subtitles, chapters, playlist), FairPlay and Widevine DRM, live streams, fullscreen, Picture-in-Picture, AirPlay (iOS), Google Cast (Android). The SDKs send Kinescope analytics.
- **`KinescopeDownloads`**: offline downloads with FairPlay (iOS) and Widevine (Android) offline licenses, and offline playback.
- **`Kinescope`**: SDK configuration (endpoint), analytics events, logs.
- **`getVideo`**: public metadata of a video (title, chapters, subtitles, qualities, attachments).

`react-native-video` is no longer used.

## Requirements

- React Native 0.76 or newer with the New Architecture (Fabric)
- iOS 15.1+
- Android 7.0+ (API 24)

## Installation

```sh
npm install @kinescope/react-native-kinescope-video
```

### iOS

On React Native 0.87 and newer the pod brings the Kinescope iOS SDK as a Swift package (`spm_dependency`), and the app `Podfile` needs no extra lines.

On React Native 0.76–0.86 the SDK is a pod. It is published by git tag, not on CocoaPods Trunk. Add it to `ios/Podfile` inside the app target:

```ruby
target 'YourApp' do
  config = use_native_modules!

  pod 'KinescopeSDK', :git => 'https://github.com/kinescope/ios-kinescope-player.git', :tag => '1.0.6'
  # KinescopeSDK (Swift) imports M3U8Kit (Objective-C), which needs a module map with static linkage.
  pod 'M3U8Kit', :modular_headers => true

  # ...
end
```

and raise the iOS version of `M3U8Kit` and `SwiftProtobuf`, which declare an older one than current Xcode accepts:

```ruby
post_install do |installer|
  react_native_post_install(installer, config[:reactNativePath])

  installer.pods_project.targets.each do |target|
    target.build_configurations.each do |build_config|
      if build_config.build_settings['IPHONEOS_DEPLOYMENT_TARGET'].to_f < 15.1
        build_config.build_settings['IPHONEOS_DEPLOYMENT_TARGET'] = '15.1'
      end
    end
  end
end
```

When the app moves to React Native 0.87+, remove the `KinescopeSDK` and `M3U8Kit` lines: otherwise the SDK comes in twice, as a pod and as a Swift package.

```sh
cd ios && pod install
```

**Fullscreen in a portrait app.** The SDK shows a landscape video fullscreen in landscape. If the app allows only portrait (the React Native template does), UIKit finds no common orientation and terminates the app. Return the orientations from the app delegate: the app stays portrait, and landscape is allowed while a Kinescope player is fullscreen:

```swift
// AppDelegate.swift
import ReactNativeKinescopeVideo

func application(_ application: UIApplication,
                 supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
  KinescopeVideoOrientation.supportedInterfaceOrientations(for: window, default: .portrait)
}
```

Without it, in a portrait-only app the player hides the fullscreen button and `enterFullscreen()` reports `onError` with `FULLSCREEN_UNSUPPORTED` instead of terminating the app.

Picture in Picture, `nowPlaying` and `playInBackground` need the `audio` background mode (`UIBackgroundModes` in `Info.plist`) and the `playback` audio session category:

```swift
// AppDelegate.swift
try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
```

### Android

The SDK is on Maven Central, which React Native projects already use. The app theme has to extend `Theme.AppCompat` (the React Native template does).

Keep `configChanges` on the main Activity so fullscreen does not restart it (the template has it).

Offline downloads show a notification on Android 13+ when the app has `POST_NOTIFICATIONS`:

```xml
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
```

Picture-in-Picture needs callbacks of the Activity. Add `android:supportsPictureInPicture="true"` to it and forward the callbacks from `MainActivity`:

```kotlin
import android.content.res.Configuration
import android.os.Bundle
import io.kinescope.reactnative.KinescopeVideoActivityHelper

class MainActivity : ReactActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    KinescopeVideoActivityHelper.pictureInPictureEnabled = true
  }

  override fun onStop() {
    KinescopeVideoActivityHelper.onStop()
    super.onStop()
  }

  override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
    super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
    KinescopeVideoActivityHelper.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
  }
}
```

Android shows the whole Activity in PiP: the player covers it for that time, so the app layout needs no change.

On iOS leaving the app while a video plays opens PiP (the system does it); with `pictureInPicture={false}` the video pauses instead.

## Usage

```tsx
import { useRef } from 'react';
import KinescopeVideo, {
  type KinescopeVideoRef,
} from '@kinescope/react-native-kinescope-video';

export function Player() {
  const player = useRef<KinescopeVideoRef>(null);

  return (
    <KinescopeVideo
      ref={player}
      style={{ width: '100%', aspectRatio: 16 / 9 }}
      videoId="4CCHqgs4MkL33akyL7jJtS"
      paused
      onLoad={({ duration, qualities }) => console.log(duration, qualities)}
      onError={({ error }) => console.warn(error.code, error.message)}
    />
  );
}
```

A full demo (player, playlist, downloads) is in [example](./example/src/App.tsx).

## `<KinescopeVideo />`

### Props

| Prop | Type | Default | Description |
| --- | --- | --- | --- |
| `videoId` | `string` | — | Video id from https://app.kinescope.io/ or a Kinescope link |
| `drmAuthToken` | `string` | | Token for the [Authorization Backend](https://docs.kinescope.com/developer-guides/authorization-backend/) (`drmauthtoken`). A new value reloads the video |
| `externalId` | `string` | | Your viewer id, sent with every analytics event |
| `offline` | `boolean` | `false` | Play the downloaded copy, see [Downloads](#downloads) |
| `paused` | `boolean` | `false` | `false` starts playback once the video loads |
| `muted` | `boolean` | `false` | |
| `volume` | `number` | `1` | `0`…`1` |
| `rate` | `number` | `1` | Playback speed |
| `repeat` | `boolean` | `false` | Play in a loop |
| `quality` | `'auto' \| 'audio' \| '720p' …` | `'auto'` | Names come in `onLoad` (`qualities`) |
| `textTrack` | `string \| null` | | Subtitle track title or language code. `null` turns subtitles off, `undefined` leaves the choice to the viewer |
| `audioTrack` | `number` | | Index in `audioTracks` of `onLoad` |
| `startTime` | `number` | | Start position in seconds on every load. Ignored for live |
| `preload` | `'none' \| 'metadata' \| 'auto' \| boolean` | `'metadata'` | Buffering. With `paused` and `'none'` the iOS player loads nothing until play |
| `maxVideoHeight` | `number` | | Preferred maximum video height, px |
| `background` | `boolean` | `false` | Background video: plays muted in a loop without controls |
| `autofocus` | `boolean` | `false` | Focus the player for a hardware keyboard / D-pad once the video loads |
| `controls` | `boolean` | `true` | Native player controls |
| `accentColor` | `ColorValue` | | Timeline and play button colour |
| `showHeader` | `boolean` | `true` | Title over the picture |
| `showFullscreenButton` | `boolean` | `true` | |
| `showChaptersButton` | `boolean` | `true` | Shown when the video has chapters |
| `showAttachments` | `boolean` | `true` | Attachments of the video in the player menu |
| `showPlaybackRate` | `boolean` | `true` | Speed row in the settings menu |
| `showSettingsButton` | `boolean` | `true` | Settings button (the "⋯" menu on narrow Android players) |
| `showSeekBar` | `boolean` | `true` | Timeline |
| `showDuration` | `boolean` | `true` | Current time and duration. Android shows the time in the narrow inline layout anyway |
| `showPlayPauseButton` | `boolean` | `true` | Play / pause button in the middle |
| `showSubtitlesButton` | `boolean` | `true` | Subtitles (CC) button. With `false` subtitles are turned on only by `textTrack` |
| `keepScreenOn` | `boolean` | `false` | Keep the screen on while the player is on screen: paused, buffering or waiting for a live broadcast. During playback the screen stays on anyway |
| `showLiveAwaitingCover` | `boolean` | `true` | Live: a cover until the broadcast starts |
| `defaultPoster` | `ImageSourcePropType` | | iOS: image in place of the built-in poster when the video has none |
| `liveAwaitingCover` | `ImageSourcePropType` | | iOS: image in place of the built-in cover before a live broadcast starts |
| `pictureInPicture` | `boolean` | `true` | PiP button. Android needs the [Activity setup](#android) |
| `fullscreenOnRotate` | `boolean` | `false` | Open fullscreen when a landscape video is turned to landscape |
| `transparent` | `boolean` | `false` | No black backdrop |
| `showDefaultPoster` | `boolean` | `true` | Built-in poster when the video has none |
| `resizeMode` | `'contain' \| 'cover' \| 'stretch'` | `'contain'` | iOS |
| `keyboardShortcuts` | `boolean` | `true` | iOS: space plays or pauses, arrows seek |
| `airPlay` | `boolean` | `true` | iOS |
| `nowPlaying` | `boolean` | `false` | iOS: Lock Screen and Control Center controls. One player at a time |
| `cast` | `boolean` | `false` | Android: Google Cast button |
| `videoScale` | `boolean` | `true` | Android: pinch to zoom and the Scale row |
| `playlist` | `{ id, title, duration?, posterUrl?, shareUrl? }[]` | | Playlist menu of the player. A choice calls `onPlaylistItemSelect`: load it by changing `videoId` |
| `playlistItemId` | `string` | | Item of `playlist` marked as playing |
| `customButtons` | `{ id, iosIcon, androidIcon }[]` | | Extra control bar buttons. `iosIcon`: SF Symbol or asset name. `androidIcon`: drawable resource name. A tap calls `onCustomButtonPress` |
| `doNotTrack` | `boolean` | `false` | No analytics events |
| `autopause` | `boolean` | `false` | Pause when another Kinescope player with `autopause` starts |
| `playInBackground` | `boolean` | `false` | Keep playing when the app goes to the background |
| `progressUpdateInterval` | `number` | `250` | `onProgress` interval, ms |

`style` and the other `View` props are supported.

On iOS `showFullscreenButton`, `pictureInPicture`, `showSettingsButton`, `showChaptersButton`, `showSubtitlesButton`, `showAttachments`, `airPlay` and `customButtons` apply when the video loads: a change reloads it.

Live streams play with the same `videoId` (or link) as videos: the player shows the Live badge, a cover until the broadcast starts and seeks within the DVR window.

### Events

| Event | Payload |
| --- | --- |
| `onLoadStart` | |
| `onLoad` | `{ duration, currentTime, naturalSize: { width, height }, qualities, subtitles, audioTracks }` |
| `onProgress` | `{ currentTime, playableDuration, seekableDuration }` |
| `onSeek` | `{ currentTime, seekTime }` |
| `onBuffer` | `{ isBuffering }` |
| `onPlaybackStateChanged` | `{ isPlaying }` |
| `onQualityChange` | `{ quality }` |
| `onFullscreenChange` | `{ isFullscreen }`. Also `onFullscreenPlayerDidPresent` / `onFullscreenPlayerDidDismiss` |
| `onPictureInPictureChange` | `{ isActive }` |
| `onPlaylistItemSelect` | `{ id }` |
| `onCustomButtonPress` | `{ id }` |
| `onAttachmentPress` | `{ id, title, url, filename }`. Android; iOS downloads attachments itself |
| `onEnd` | |
| `onError` | `{ error: { message, code } }`. `code`: `LOAD_FAILED`, `PLAYBACK_FAILED`, `PLAYBACK_STALLED`, `NOT_DOWNLOADED`, `DRM_NOT_SUPPORTED` (also a protected live stream on Android below 7.1), `FULLSCREEN_UNSUPPORTED`, or an ExoPlayer error name |
| `onManifestLoadStart`, `onManifestLoad`, `onManifestError` | Metadata from [`getVideo`](#video-metadata), requested only when one of them is set |

### Ref

```ts
player.current?.play();          // resume()
player.current?.pause();
player.current?.seek(30);        // seconds
player.current?.seekBy(-10);
player.current?.enterFullscreen(); // presentFullscreenPlayer()
player.current?.exitFullscreen();  // dismissFullscreenPlayer()
```

## Configuration

```ts
import { Kinescope } from '@kinescope/react-native-kinescope-video';

Kinescope.configure({
  endpoint: 'https://video.your-domain.com/', // custom player domain for {videoId}.json
});

Kinescope.sdkVersion; // version of the native SDK
Kinescope.userAgent; // KinescopeReactNative/2.0.0 (iOS 26.6; ios-kinescope-player 1.0.6)
Kinescope.setLoggingEnabled(true); // iOS: the SDK logs only in Debug builds. Android always logs to logcat

const subscription = Kinescope.addAnalyticsListener(({ event, data }) => {});
subscription.remove();
```

Call `configure` once at launch, before the first player.

Every Kinescope request of the players, downloads and `getVideo` has the same `User-Agent`: the package, its version, the platform and the native SDK, e.g. `KinescopeReactNative/2.0.0 (Android 16; kotlin-kinescope-player 0.1.23)`. The server picks the DRM by `User-Agent`, so it is not configurable.

## Downloads

```ts
import KinescopeVideo, { KinescopeDownloads } from '@kinescope/react-native-kinescope-video';

const qualities = await KinescopeDownloads.getQualities(videoId); // [{ name: '720p', height: 720 }, …]
await KinescopeDownloads.start(videoId, { height: 720, drmAuthToken });

const subscription = KinescopeDownloads.addListener((download) => {
  // { videoId, state, progress (0…1), title, duration, posterUrl, height, error, bytesDownloaded }
});

await KinescopeDownloads.pause(videoId);
await KinescopeDownloads.resume(videoId);
await KinescopeDownloads.remove(videoId); // cancels or deletes, with the offline license
await KinescopeDownloads.removeAll();
await KinescopeDownloads.getAll();
await KinescopeDownloads.get(videoId);
await KinescopeDownloads.isDownloaded(videoId);

<KinescopeVideo videoId={videoId} offline />;
```

`state`: `queued`, `downloading`, `paused`, `completed`, `failed`, `removed`.

A live stream cannot be downloaded: `start` and `getQualities` reject it with the `LIVE_NOT_DOWNLOADABLE` code.

- iOS: HLS download through `AVAssetDownloadURLSession` with a persistent FairPlay key. Downloads continue in the background and resume after the app restarts. FairPlay does not work in the Simulator.
- Android: media3 download service of the SDK. A protected video gets an offline Widevine license before the download starts and plays without a network. `drmAuthToken` of `start` goes into the license request. `bytesDownloaded` is reported on Android only.

## Video metadata

```ts
import { getVideo } from '@kinescope/react-native-kinescope-video';

const video = await getVideo(videoId, { drmAuthToken });
// { id, type, title, subtitle, description, posterUrl, duration, chapters, subtitles,
//   quality, attachments, liveStartsAt, hasDrm, hlsLink, dashLink, workspaceId, projectId, folderId }
```

`chapters[].time` is in seconds. `parseVideoId(link)` gets the id out of a Kinescope link.

## Limitations

- **DRM videos need a real device.** FairPlay does not work in the iOS Simulator, and the Kinescope license server gives no usable license to the software Widevine (L3) of the Android emulator — the demo app of the Android SDK fails there the same way. In both cases the player reports `onError` with `DRM_NOT_SUPPORTED`.
- On iOS a paused video with `preload` other than `'none'` plays muted until its first frame and then pauses: the SDK loads a video only on play. This warm-up sends no analytics and does not trigger `autopause`.
- iOS: `maxVideoHeight` caps the bitrate of the loaded video; setting it back to `0` lifts the cap from the next load.
- `onLoad` reports `naturalSize` once the first frame is known; on iOS `duration` of a live stream is the end of the seekable range.
- The Shorts feed of the SDKs is not exposed.

## Migration from 1.x

1.x rendered [react-native-video](https://github.com/TheWidlarzGroup/react-native-video). 2.0 renders the native Kinescope SDK player.

- Remove `react-native-video` and `@react-native-async-storage/async-storage` if nothing else uses them.
- iOS: on React Native 0.87+ nothing is added to the Podfile, the pod brings `KinescopeSDK` as a Swift package. On 0.76–0.86 add `KinescopeSDK` to the Podfile by git tag. See [iOS](#ios).
- The New Architecture is required.
- `controls` is now `true` by default and shows the Kinescope player UI. Pass `controls={false}` for a bare picture.
- `selectedTextTrack` / `textTracks` → `textTrack`.
- `autoSeekChangeQuality` is gone: the SDKs keep the position when the quality changes.
- `posterResizeMode` and the rest of the `react-native-video` props are gone. The SDK shows the poster of the video.
- `onFullscreenPlayerWillPresent` → `onFullscreenPlayerDidPresent` / `onFullscreenChange`.
- `onManifestLoad`: `chapters[].time` is now in seconds (was milliseconds), and the payload has more fields.
- The ref has `seek`, `seekBy`, `play` (`resume`), `pause`, `enterFullscreen` (`presentFullscreenPlayer`), `exitFullscreen` (`dismissFullscreenPlayer`).
- Analytics is sent by the SDKs. The JavaScript metrics, protobuf and polyfill dependencies are removed.

## Development

```sh
npm install
npm run typecheck && npm run lint
npm run example -- start      # Metro for the example app
npm run example -- ios        # or android
```

### Tests

| Command | What it checks |
| --- | --- |
| `npm test` | Jest: every prop, event and ref method of `<KinescopeVideo />`, `Kinescope`, `KinescopeDownloads`, `getVideo`, `parseVideoId` |
| `npm run test:android` | JUnit: quality and colour props, download state and license URL, config and `User-Agent`, live start time, download metadata, events |
| `npm run test:ios` | XCTest: the props of the player view, its layout (rebuilt only on a change), SDK configuration and `User-Agent`, download progress and errors, orientation helper, player view |
| `npm run e2e:android` | The self-test of the example app on an emulator or device: playback, seek, speed, quality, tracks, fullscreen, end and loop, errors, background playback, rotation, autopause, downloads and offline playback |
| `npm run e2e:ios` | The same self-test in a booted iOS Simulator |
| `npm run e2e:ios:device -- <device id>` | The same self-test on a connected iPhone (a Release build, see the script) |

The e2e scripts start the self-test (`kinescopeexample://selftest` on Android, the `-kinescopeSelfTest 1` launch argument on iOS), do the device steps the test asks for (background, rotation) and exit with an error on a failed step. The self-test is also a button in the example app. Debug builds need Metro running.

Checked by hand: the Picture-in-Picture button, Google Cast, taps on custom buttons, playlist items and attachments, and DRM (a real device only).

## License

MIT
