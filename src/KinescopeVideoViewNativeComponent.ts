import type * as React from 'react';
import {
  codegenNativeCommands,
  codegenNativeComponent,
  type CodegenTypes,
  type ColorValue,
  type HostComponent,
  type ViewProps,
} from 'react-native';

export type NativeEmptyEvent = Readonly<{}>;

export type NativeLoadEvent = Readonly<{
  duration: CodegenTypes.Double;
  currentTime: CodegenTypes.Double;
  naturalWidth: CodegenTypes.Double;
  naturalHeight: CodegenTypes.Double;
  qualities: string[];
  subtitles: string[];
  audioTracks: string[];
}>;

export type NativeProgressEvent = Readonly<{
  currentTime: CodegenTypes.Double;
  playableDuration: CodegenTypes.Double;
  seekableDuration: CodegenTypes.Double;
}>;

export type NativeSeekEvent = Readonly<{
  currentTime: CodegenTypes.Double;
  seekTime: CodegenTypes.Double;
}>;

export type NativeErrorEvent = Readonly<{
  message: string;
  code: string;
}>;

export type NativeBufferEvent = Readonly<{
  isBuffering: boolean;
}>;

export type NativePlaybackStateEvent = Readonly<{
  isPlaying: boolean;
}>;

export type NativeQualityEvent = Readonly<{
  quality: string;
}>;

export type NativeFullscreenEvent = Readonly<{
  isFullscreen: boolean;
}>;

export type NativeIdEvent = Readonly<{
  id: string;
}>;

export type NativeAttachmentEvent = Readonly<{
  id: string;
  title: string;
  url: string;
  filename: string;
}>;

export type NativePictureInPictureEvent = Readonly<{
  isActive: boolean;
}>;

export type NativePlaylistItem = Readonly<{
  id: string;
  title: string;
  /** Seconds, 0 when unknown. */
  duration: CodegenTypes.Double;
  posterUrl: string;
  shareUrl: string;
}>;

export type NativeCustomButton = Readonly<{
  id: string;
  /** SF Symbol or asset catalog image name. */
  iosIcon: string;
  /** Drawable resource name. */
  androidIcon: string;
}>;

export interface NativeProps extends ViewProps {
  /** Video id or a Kinescope link. */
  videoId: string;
  drmAuthToken?: string;
  /** Empty string keeps the SDK default (`https://kinescope.io/`). */
  referer?: string;
  externalId?: string;

  paused?: CodegenTypes.WithDefault<boolean, true>;
  muted?: CodegenTypes.WithDefault<boolean, false>;
  volume?: CodegenTypes.WithDefault<CodegenTypes.Float, 1.0>;
  rate?: CodegenTypes.WithDefault<CodegenTypes.Float, 1.0>;
  repeat?: CodegenTypes.WithDefault<boolean, false>;
  /** `auto`, `audio`, or a height such as `720p`. */
  quality?: CodegenTypes.WithDefault<string, 'auto'>;
  /** Subtitle track (title or language). `off` turns subtitles off, empty string keeps the player choice. */
  textTrack?: CodegenTypes.WithDefault<string, ''>;
  /** Start position in seconds on every load. A negative value means "from the beginning". */
  startTime?: CodegenTypes.WithDefault<CodegenTypes.Double, -1.0>;
  /** `none`, `metadata` or `auto`. */
  preload?: CodegenTypes.WithDefault<string, 'metadata'>;

  controls?: CodegenTypes.WithDefault<boolean, true>;
  showFullscreenButton?: CodegenTypes.WithDefault<boolean, true>;
  pictureInPicture?: CodegenTypes.WithDefault<boolean, true>;
  accentColor?: ColorValue;

  doNotTrack?: CodegenTypes.WithDefault<boolean, false>;
  autopause?: CodegenTypes.WithDefault<boolean, false>;
  playInBackground?: CodegenTypes.WithDefault<boolean, false>;
  progressUpdateInterval?: CodegenTypes.WithDefault<CodegenTypes.Double, 250.0>;

  /** Play the downloaded copy of the video, see `KinescopeDownloads`. */
  offline?: CodegenTypes.WithDefault<boolean, false>;
  /** Background video: autoplay, muted, loop, no controls. */
  background?: CodegenTypes.WithDefault<boolean, false>;
  autofocus?: CodegenTypes.WithDefault<boolean, false>;
  showHeader?: CodegenTypes.WithDefault<boolean, true>;
  transparent?: CodegenTypes.WithDefault<boolean, false>;
  showDefaultPoster?: CodegenTypes.WithDefault<boolean, true>;
  /** `contain`, `cover` or `stretch` (iOS). */
  resizeMode?: CodegenTypes.WithDefault<string, 'contain'>;
  showPlaybackRate?: CodegenTypes.WithDefault<boolean, true>;
  showSettingsButton?: CodegenTypes.WithDefault<boolean, true>;
  showSeekBar?: CodegenTypes.WithDefault<boolean, true>;
  showDuration?: CodegenTypes.WithDefault<boolean, true>;
  showPlayPauseButton?: CodegenTypes.WithDefault<boolean, true>;
  showChaptersButton?: CodegenTypes.WithDefault<boolean, true>;
  showSubtitlesButton?: CodegenTypes.WithDefault<boolean, true>;
  showAttachments?: CodegenTypes.WithDefault<boolean, true>;
  /** Keep the screen on while the player is on screen, paused too. */
  keepScreenOn?: CodegenTypes.WithDefault<boolean, false>;
  /** Live: a cover until the broadcast starts. */
  showLiveAwaitingCover?: CodegenTypes.WithDefault<boolean, true>;
  /** iOS: image URI in place of the built-in poster. */
  defaultPosterUri?: CodegenTypes.WithDefault<string, ''>;
  /** iOS: image URI in place of the built-in live cover. */
  liveAwaitingCoverUri?: CodegenTypes.WithDefault<string, ''>;
  fullscreenOnRotate?: CodegenTypes.WithDefault<boolean, false>;
  keyboardShortcuts?: CodegenTypes.WithDefault<boolean, true>;
  videoScale?: CodegenTypes.WithDefault<boolean, true>;
  airPlay?: CodegenTypes.WithDefault<boolean, true>;
  cast?: CodegenTypes.WithDefault<boolean, false>;
  nowPlaying?: CodegenTypes.WithDefault<boolean, false>;
  /** Preferred maximum video height in pixels, 0 for no limit. */
  maxVideoHeight?: CodegenTypes.WithDefault<CodegenTypes.Double, 0.0>;
  /** Index in `audioTracks` of `onLoad`, -1 keeps the default track. */
  audioTrack?: CodegenTypes.WithDefault<CodegenTypes.Int32, -1>;
  playlist?: ReadonlyArray<NativePlaylistItem>;
  playlistItemId?: CodegenTypes.WithDefault<string, ''>;
  customButtons?: ReadonlyArray<NativeCustomButton>;

  onLoadStart?: CodegenTypes.DirectEventHandler<NativeEmptyEvent>;
  onLoad?: CodegenTypes.DirectEventHandler<NativeLoadEvent>;
  onProgress?: CodegenTypes.DirectEventHandler<NativeProgressEvent>;
  onSeek?: CodegenTypes.DirectEventHandler<NativeSeekEvent>;
  onEnd?: CodegenTypes.DirectEventHandler<NativeEmptyEvent>;
  onError?: CodegenTypes.DirectEventHandler<NativeErrorEvent>;
  onBuffer?: CodegenTypes.DirectEventHandler<NativeBufferEvent>;
  onPlaybackStateChanged?: CodegenTypes.DirectEventHandler<NativePlaybackStateEvent>;
  onQualityChange?: CodegenTypes.DirectEventHandler<NativeQualityEvent>;
  onFullscreenChange?: CodegenTypes.DirectEventHandler<NativeFullscreenEvent>;
  onPlaylistItemSelect?: CodegenTypes.DirectEventHandler<NativeIdEvent>;
  onCustomButtonPress?: CodegenTypes.DirectEventHandler<NativeIdEvent>;
  onAttachmentPress?: CodegenTypes.DirectEventHandler<NativeAttachmentEvent>;
  onPictureInPictureChange?: CodegenTypes.DirectEventHandler<NativePictureInPictureEvent>;
}

type ComponentType = HostComponent<NativeProps>;

interface NativeCommands {
  play: (viewRef: React.ElementRef<ComponentType>) => void;
  pause: (viewRef: React.ElementRef<ComponentType>) => void;
  seekBy: (
    viewRef: React.ElementRef<ComponentType>,
    offset: CodegenTypes.Double
  ) => void;
  seek: (
    viewRef: React.ElementRef<ComponentType>,
    time: CodegenTypes.Double
  ) => void;
  enterFullscreen: (viewRef: React.ElementRef<ComponentType>) => void;
  exitFullscreen: (viewRef: React.ElementRef<ComponentType>) => void;
}

export const Commands: NativeCommands = codegenNativeCommands<NativeCommands>({
  supportedCommands: [
    'play',
    'pause',
    'seek',
    'seekBy',
    'enterFullscreen',
    'exitFullscreen',
  ],
});

export default codegenNativeComponent<NativeProps>(
  'KinescopeVideoView'
) as ComponentType;
