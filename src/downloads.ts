import type { EventSubscription } from 'react-native';
import NativeKinescopeModule, {
  type NativeDownload,
} from './NativeKinescopeModule';
import { fetchManifest, parseVideoId } from './manifest';

export type DownloadState =
  'queued' | 'downloading' | 'paused' | 'completed' | 'failed' | 'removed';

export type KinescopeDownload = {
  videoId: string;
  state: DownloadState;
  /** 0…1 */
  progress: number;
  /** Android only, 0 on iOS. */
  bytesDownloaded: number;
  title: string;
  /** Seconds. */
  duration: number;
  posterUrl?: string;
  /** Height of the downloaded rendition, 0 when the SDK picked it. */
  height: number;
  error?: string;
};

export type DownloadQuality = {
  /** `1080p`, `720p`, … */
  name: string;
  height: number;
};

export type StartDownloadOptions = {
  /** Height from `getQualities`. Default: the SDK picks the rendition. */
  height?: number;
  /** Token for the Authorization Backend (`drmauthtoken`). */
  drmAuthToken?: string;
};

/**
 * A live stream has nothing to download: it is turned down with `LIVE_NOT_DOWNLOADABLE`
 * before the native call. When the metadata does not load, the native side reports the error.
 */
async function rejectLive(videoId: string, drmAuthToken?: string) {
  const video = await fetchManifest(videoId, { drmAuthToken }).catch(
    () => undefined
  );
  if (video?.type === 'live') {
    throw Object.assign(new Error('A live stream cannot be downloaded'), {
      code: 'LIVE_NOT_DOWNLOADABLE',
    });
  }
}

function toDownload(native: NativeDownload): KinescopeDownload {
  return {
    videoId: native.videoId,
    state: native.state as DownloadState,
    progress: native.progress,
    bytesDownloaded: native.bytesDownloaded,
    title: native.title,
    duration: native.duration,
    posterUrl: native.posterUrl || undefined,
    height: native.height,
    error: native.error || undefined,
  };
}

/**
 * Offline downloads of Kinescope videos, with FairPlay (iOS) and Widevine (Android)
 * offline licenses. Play a downloaded video with `<KinescopeVideo videoId={id} offline />`.
 */
export const KinescopeDownloads = {
  /** Renditions that can be downloaded, highest first. */
  async getQualities(
    videoId: string,
    options: { drmAuthToken?: string } = {}
  ): Promise<DownloadQuality[]> {
    await rejectLive(videoId, options.drmAuthToken);
    const qualities = await NativeKinescopeModule.getDownloadQualities(
      parseVideoId(videoId),
      options.drmAuthToken ?? ''
    );
    return qualities.map((quality) => ({
      name: quality.name,
      height: quality.height,
    }));
  },

  /**
   * Starts a download. Resolves once it is queued; follow it with `addListener`.
   * A live stream is rejected with `LIVE_NOT_DOWNLOADABLE`.
   */
  async start(
    videoId: string,
    options: StartDownloadOptions = {}
  ): Promise<void> {
    await rejectLive(videoId, options.drmAuthToken);
    return NativeKinescopeModule.startDownload(parseVideoId(videoId), {
      height: options.height ?? 0,
      drmAuthToken: options.drmAuthToken ?? '',
    });
  },

  pause(videoId: string): Promise<void> {
    return NativeKinescopeModule.pauseDownload(parseVideoId(videoId));
  },

  resume(videoId: string): Promise<void> {
    return NativeKinescopeModule.resumeDownload(parseVideoId(videoId));
  },

  /** Cancels a running download or deletes a downloaded video with its offline license. */
  remove(videoId: string): Promise<boolean> {
    return NativeKinescopeModule.removeDownload(parseVideoId(videoId));
  },

  removeAll(): Promise<void> {
    return NativeKinescopeModule.removeAllDownloads();
  },

  /** Downloads in progress and downloaded videos. */
  async getAll(): Promise<KinescopeDownload[]> {
    const downloads = await NativeKinescopeModule.getDownloads();
    return downloads.map(toDownload);
  },

  async get(videoId: string): Promise<KinescopeDownload | undefined> {
    const id = parseVideoId(videoId);
    const downloads = await KinescopeDownloads.getAll();
    return downloads.find((download) => download.videoId === id);
  },

  async isDownloaded(videoId: string): Promise<boolean> {
    const download = await KinescopeDownloads.get(videoId);
    return download?.state === 'completed';
  },

  /** Progress and state changes of every download. */
  addListener(
    listener: (download: KinescopeDownload) => void
  ): EventSubscription {
    return NativeKinescopeModule.onDownloadChange((native) =>
      listener(toDownload(native))
    );
  },
};
