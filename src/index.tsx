import KinescopeVideo from './KinescopeVideo';

export default KinescopeVideo;
export { KinescopeVideo };
export { fetchManifest, getVideo, parseVideoId } from './manifest';
export { Kinescope } from './Kinescope';
export type { KinescopeAnalyticsEvent, KinescopeConfig } from './Kinescope';
export { KinescopeDownloads } from './downloads';
export type {
  DownloadQuality,
  DownloadState,
  KinescopeDownload,
  StartDownloadOptions,
} from './downloads';
export type { FetchManifestOptions } from './manifest';
export type {
  AttachmentTypes,
  ChapterTypes,
  CustomButton,
  KinescopeVideoMetadata,
  OnAttachmentPressData,
  OnCustomButtonPressData,
  OnPictureInPictureChangeData,
  OnPlaylistItemSelectData,
  PlaylistItem,
  ResizeModeTypes,
  KinescopeVideoEvents,
  KinescopeVideoProps,
  KinescopeVideoRef,
  ManifestEventLoadTypes,
  ManifestEventsTypes,
  MediaTypeTypes,
  OnBufferData,
  OnFullscreenChangeData,
  OnLoadData,
  OnPlaybackStateChangedData,
  OnProgressData,
  OnQualityChangeData,
  OnSeekData,
  OnVideoErrorData,
  PreloadTypes,
  QualityNameTypes,
  QualityTypes,
  SubtitleTypes,
} from './types';

/** @deprecated Use `KinescopeVideoProps`. */
export type { KinescopeVideoProps as ReactNativeKinescopeVideoProps } from './types';
