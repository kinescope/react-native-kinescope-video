# Changelog

All notable changes to this project will be documented in this file. See [standard-version](https://github.com/conventional-changelog/standard-version) for commit guidelines.

## [2.0.0](https://github.com/kinescope/react-native-kinescope-video/compare/v1.3.3...v2.0.0) (2026-12-01)

### ⚠ BREAKING CHANGES

* The player is the native Kinescope SDK instead of `react-native-video`: [ios-kinescope-player](https://github.com/kinescope/ios-kinescope-player) 1.0.6 and [kotlin-kinescope-player](https://github.com/kinescope/kotlin-kinescope-player) 0.1.23
* React Native 0.76+ with the New Architecture (Fabric) is required. The package is a Fabric native component
* iOS: on React Native 0.87+ the pod brings `KinescopeSDK` as a Swift package (`spm_dependency`) and the app Podfile needs nothing; on 0.76–0.86 the app Podfile adds `KinescopeSDK` by git tag, see README
* `react-native-video` and `@react-native-async-storage/async-storage` are no longer peer dependencies
* `controls` defaults to `true` and shows the Kinescope player UI
* `onManifestLoad`: `chapters[].time` is in seconds (was milliseconds)
* Removed: `autoSeekChangeQuality`, `posterResizeMode`, `selectedTextTrack`, `textTracks` and the other `react-native-video` props. Use `textTrack` for subtitles
* Analytics is sent by the native SDKs; the JavaScript metrics, protobuf and polyfill dependencies are removed

### Features

* `<KinescopeVideo />` on the native SDK player: FairPlay and Widevine DRM, live streams, quality, speed, subtitles, chapters and playlist menus, fullscreen, Picture-in-Picture, AirPlay (iOS), Google Cast (Android)
* Props: `offline`, `repeat`, `textTrack`, `audioTrack`, `startTime`, `maxVideoHeight`, `background`, `autofocus`, `accentColor`, `showHeader`, `showFullscreenButton`, `showChaptersButton`, `showAttachments`, `showPlaybackRate`, `showSettingsButton`, `showSeekBar`, `showDuration`, `showPlayPauseButton`, `pictureInPicture`, `fullscreenOnRotate`, `transparent`, `showDefaultPoster`, `resizeMode`, `keyboardShortcuts`, `airPlay`, `nowPlaying`, `cast`, `videoScale`, `playlist`, `playlistItemId`, `customButtons`, `doNotTrack`, `autopause`, `playInBackground`
* Events: `onBuffer`, `onPlaybackStateChanged`, `onQualityChange`, `onFullscreenChange`, `onPictureInPictureChange`, `onPlaylistItemSelect`, `onCustomButtonPress`, `onAttachmentPress`; `onLoad` reports `qualities`, `subtitles`, `audioTracks`
* Ref: `play`, `pause`, `seek`, `seekBy`, `enterFullscreen`, `exitFullscreen`
* `KinescopeDownloads`: offline downloads with FairPlay / Widevine offline licenses, progress events, pause, resume, removal; offline playback with `offline`. A live stream is rejected with `LIVE_NOT_DOWNLOADABLE`
* `Kinescope`: `configure({ endpoint })`, SDK version, `userAgent`, analytics listener, logs
* Every Kinescope request sends `User-Agent: KinescopeReactNative/<version> (<platform> <os version>; <native SDK> <version>)`
* `getVideo` / `fetchManifest`: full public metadata; `videoId` accepts Kinescope links
* Android: `KinescopeVideoActivityHelper` for Picture-in-Picture
* iOS: `KinescopeVideoOrientation` for fullscreen of landscape videos in portrait apps; without it the fullscreen button is hidden instead of the app terminating
* `onError` with `DRM_NOT_SUPPORTED` for a protected video in the iOS Simulator or the Android emulator, where DRM cannot play, and for a protected live stream on Android below 7.1
* Props: `showSubtitlesButton`, `keepScreenOn`, `showLiveAwaitingCover`, `defaultPoster` and `liveAwaitingCover` (iOS)
* Android: `showSettingsButton`, `showSeekBar`, `showDuration` and `showPlayPauseButton` work as on iOS
* Android: the screen stays on while the video plays
* Android: a live broadcast on air starts without the poster flashing before the first frame
* Android: Picture-in-Picture shows only the video, whatever the app lays out around the player, and its button works in fullscreen too
* Example app on React Native 0.88 with downloads and a playlist

### [1.3.3](https://github.com/kinescope/react-native-kinescope-video/compare/v1.3.2...v1.3.3) (2026-10-16)

### Bug Fixes

* drm: `drmAuthToken` passed after mount was ignored, license requests were sent with an empty token

### [1.3.2](https://github.com/kinescope/react-native-kinescope-video/compare/v1.3.1...v1.3.2) (2026-10-02)

### Bug Fixes

* ios: infinite reload with react-native-video 6.19.x
* metrics: unhandled promise rejection "Cannot read property 'blobId' of undefined"

### Docs

* recommend react-native-video ^6.19.0, note Android subtitles limitation

### [1.3.1](https://github.com/kinescope/react-native-kinescope-video/compare/v1.3.0...v1.3.1) (2024-07-22)

## [1.3.0](https://github.com/kinescope/react-native-kinescope-video/compare/v1.2.6...v1.3.0) (2024-07-22)

### Update

* react-native-video ([f6fe762](https://github.com/kinescope/react-native-kinescope-video/commit/f6fe7629cff5f42d94b30f3dd089899b2aa63a18))

### [1.2.6](https://github.com/kinescope/react-native-kinescope-video/compare/v1.2.5...v1.2.6) (2024-04-22)

### Bug Fixes

* fix force widevine

### [1.2.5](https://github.com/kinescope/react-native-kinescope-video/compare/v1.2.0...v1.2.5) (2024-02-21)

## [1.2.0](https://github.com/kinescope/react-native-kinescope-video/compare/v1.1.3...v1.2.0) (2024-02-21)

### Features

* drm ([5b8370f](https://github.com/kinescope/react-native-kinescope-video/commit/5b8370f89e5f856c4f28d217d3344543011467c9))

### [1.1.3](https://github.com/kinescope/react-native-kinescope-video/compare/v1.1.2...v1.1.3) (2023-09-14)

### Features

* referer ([aea0348](https://github.com/kinescope/react-native-kinescope-video/commit/aea034837b85c27705f0da915d402dddb15eeb1b))

### [1.1.2](https://github.com/kinescope/react-native-kinescope-video/compare/v1.1.1...v1.1.2) (2022-09-02)

### Bug Fixes

* MediaTypeTypes ([65e0a92](https://github.com/kinescope/react-native-kinescope-video/commit/65e0a92eb6ca71098093eacbf5172938a1d6b9b0))

### [1.1.1](https://github.com/kinescope/react-native-kinescope-video/compare/v1.1.0...v1.1.1) (2022-08-10)

### Bug Fixes

* quality getSelectedVideoTrack ([b9d328c](https://github.com/kinescope/react-native-kinescope-video/commit/b9d328cd35bdde3f4e1764c9026fb88ef206ff42))

## [1.1.0](https://github.com/kinescope/react-native-kinescope-video/compare/v1.0.1...v1.1.0) (2022-08-05)

### Features

* autoSeekChangeQuality ([b9109dd](https://github.com/kinescope/react-native-kinescope-video/commit/b9109dd5f8247e4c31c5c5e94b30903ec86f0eaa))
* quality ([86d4125](https://github.com/kinescope/react-native-kinescope-video/commit/86d41250af9d7580bcff7162d30b7990bf21a859))
* sort quality ([9889e4a](https://github.com/kinescope/react-native-kinescope-video/commit/9889e4a597d090151f65db90f2997fb0efb47290))

### 1.0.1 (2022-06-08)

### Bug Fixes

* only hls

### 1.0.0 (2022-06-06)

* init release
