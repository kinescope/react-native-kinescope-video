import {
  forwardRef,
  useCallback,
  useEffect,
  useImperativeHandle,
  useMemo,
  useRef,
  type ElementRef,
  type ForwardedRef,
} from 'react';
import {
  Image,
  type ImageSourcePropType,
  type NativeSyntheticEvent,
} from 'react-native';
import NativeKinescopeVideoView, {
  Commands,
  type NativeAttachmentEvent,
  type NativeBufferEvent,
  type NativeErrorEvent,
  type NativeFullscreenEvent,
  type NativeIdEvent,
  type NativeLoadEvent,
  type NativePictureInPictureEvent,
  type NativePlaybackStateEvent,
  type NativeProgressEvent,
  type NativeQualityEvent,
  type NativeSeekEvent,
} from './KinescopeVideoViewNativeComponent';
import { fetchManifest, parseVideoId } from './manifest';
import type {
  CustomButton,
  KinescopeVideoProps,
  KinescopeVideoRef,
  PreloadTypes,
} from './types';

type NativeRef = ElementRef<typeof NativeKinescopeVideoView>;
type Handler<T> = (event: NativeSyntheticEvent<T>) => void;

const EMPTY_BUTTONS: CustomButton[] = [];

function normalizePreload(
  preload: KinescopeVideoProps['preload']
): PreloadTypes {
  if (preload === true) {
    return 'auto';
  }
  if (preload === false || preload === undefined) {
    return 'metadata';
  }
  return preload;
}

function normalizeTextTrack(
  textTrack: KinescopeVideoProps['textTrack']
): string {
  if (textTrack === null) {
    return 'off';
  }
  return textTrack ?? '';
}

/** URI of an image prop: `require('./poster.png')` or `{ uri }`. */
function imageUri(source: ImageSourcePropType | undefined): string {
  // `[{ uri }]` is an image source too: the native side takes one URI.
  const single = Array.isArray(source) ? source[0] : source;
  if (single === undefined || single === null) {
    return '';
  }
  return Image.resolveAssetSource(single)?.uri ?? '';
}

/** Keeps the latest value without re-running effects that read it. */
function useLatest<T>(value: T) {
  const ref = useRef(value);
  ref.current = value;
  return ref;
}

function useManifestEvents({
  videoId,
  referer,
  drmAuthToken,
  onManifestLoadStart,
  onManifestLoad,
  onManifestError,
}: Pick<
  KinescopeVideoProps,
  | 'videoId'
  | 'referer'
  | 'drmAuthToken'
  | 'onManifestLoadStart'
  | 'onManifestLoad'
  | 'onManifestError'
>) {
  const handlers = useLatest({
    onManifestLoadStart,
    onManifestLoad,
    onManifestError,
  });
  const wanted = Boolean(
    onManifestLoadStart || onManifestLoad || onManifestError
  );

  useEffect(() => {
    if (!wanted || !videoId) {
      return undefined;
    }
    const controller = new AbortController();
    handlers.current.onManifestLoadStart?.();
    fetchManifest(videoId, {
      referer,
      drmAuthToken,
      signal: controller.signal,
    })
      .then((manifest) => {
        if (!controller.signal.aborted) {
          handlers.current.onManifestLoad?.(manifest);
        }
      })
      .catch((error) => {
        if (!controller.signal.aborted) {
          handlers.current.onManifestError?.(error);
        }
      });
    return () => controller.abort();
  }, [wanted, videoId, referer, drmAuthToken, handlers]);
}

/** Passes the native event to a JS handler; nothing is sent from native when the handler is not set. */
function useNativeHandler<T, R>(
  handler: ((data: R) => void) | undefined,
  map: (event: T) => R
): Handler<T> | undefined {
  const latest = useLatest({ handler, map });
  const stable = useCallback<Handler<T>>(
    ({ nativeEvent }) =>
      latest.current.handler?.(latest.current.map(nativeEvent)),
    [latest]
  );
  return handler ? stable : undefined;
}

function copy<T extends object>(value: T): T {
  return { ...value };
}

function KinescopeVideo(
  props: KinescopeVideoProps,
  ref: ForwardedRef<KinescopeVideoRef>
) {
  const {
    videoId,
    drmAuthToken,
    referer,
    externalId,
    paused = false,
    muted = false,
    volume = 1,
    rate = 1,
    repeat = false,
    quality = 'auto',
    textTrack,
    startTime,
    preload,
    controls = true,
    showFullscreenButton = true,
    pictureInPicture = true,
    accentColor,
    doNotTrack = false,
    autopause = false,
    playInBackground = false,
    progressUpdateInterval = 250,
    offline = false,
    background = false,
    autofocus = false,
    showHeader = true,
    transparent = false,
    showDefaultPoster = true,
    resizeMode = 'contain',
    showPlaybackRate = true,
    showSettingsButton = true,
    showSeekBar = true,
    showDuration = true,
    showPlayPauseButton = true,
    showChaptersButton = true,
    showSubtitlesButton = true,
    showAttachments = true,
    keepScreenOn = false,
    showLiveAwaitingCover = true,
    defaultPoster,
    liveAwaitingCover,
    fullscreenOnRotate = false,
    keyboardShortcuts = true,
    videoScale = true,
    airPlay = true,
    cast = false,
    nowPlaying = false,
    maxVideoHeight = 0,
    audioTrack,
    playlist,
    playlistItemId,
    customButtons,

    onManifestLoadStart,
    onManifestLoad,
    onManifestError,

    onLoadStart,
    onLoad,
    onProgress,
    onSeek,
    onEnd,
    onError,
    onBuffer,
    onPlaybackStateChanged,
    onQualityChange,
    onFullscreenChange,
    onFullscreenPlayerDidPresent,
    onFullscreenPlayerDidDismiss,
    onPlaylistItemSelect,
    onCustomButtonPress,
    onAttachmentPress,
    onPictureInPictureChange,
    ...rest
  } = props;

  const nativeRef = useRef<NativeRef | null>(null);
  // The same id `KinescopeDownloads` stores a download under, also for a Kinescope link.
  const nativeVideoId = useMemo(() => parseVideoId(videoId), [videoId]);

  useManifestEvents({
    videoId,
    referer,
    drmAuthToken,
    onManifestLoadStart,
    onManifestLoad,
    onManifestError,
  });

  useImperativeHandle(ref, () => {
    const run = (command: (view: NativeRef) => void) => () => {
      if (nativeRef.current) {
        command(nativeRef.current);
      }
    };
    const play = run(Commands.play);
    const enterFullscreen = run(Commands.enterFullscreen);
    const exitFullscreen = run(Commands.exitFullscreen);
    return {
      play,
      resume: play,
      pause: run(Commands.pause),
      seek: (time: number) => {
        if (nativeRef.current && Number.isFinite(time)) {
          Commands.seek(nativeRef.current, Math.max(0, time));
        }
      },
      seekBy: (offset: number) => {
        if (nativeRef.current && Number.isFinite(offset)) {
          Commands.seekBy(nativeRef.current, offset);
        }
      },
      enterFullscreen,
      exitFullscreen,
      presentFullscreenPlayer: enterFullscreen,
      dismissFullscreenPlayer: exitFullscreen,
    };
  }, []);

  const handleLoadStart = useNativeHandler(onLoadStart, () => undefined);
  const handleLoad = useNativeHandler(onLoad, (event: NativeLoadEvent) => ({
    duration: event.duration,
    currentTime: event.currentTime,
    naturalSize: { width: event.naturalWidth, height: event.naturalHeight },
    qualities: [...event.qualities],
    subtitles: [...event.subtitles],
    audioTracks: [...event.audioTracks],
  }));
  const handleProgress = useNativeHandler(
    onProgress,
    copy<NativeProgressEvent>
  );
  const handleSeek = useNativeHandler(onSeek, copy<NativeSeekEvent>);
  const handleEnd = useNativeHandler(onEnd, () => undefined);
  const handleError = useNativeHandler(onError, (event: NativeErrorEvent) => ({
    error: { message: event.message, code: event.code },
  }));
  const handleBuffer = useNativeHandler(onBuffer, copy<NativeBufferEvent>);
  const handlePlaybackStateChanged = useNativeHandler(
    onPlaybackStateChanged,
    copy<NativePlaybackStateEvent>
  );
  const handleQualityChange = useNativeHandler(
    onQualityChange,
    copy<NativeQualityEvent>
  );
  const handlePlaylistItemSelect = useNativeHandler(
    onPlaylistItemSelect,
    copy<NativeIdEvent>
  );
  const handleCustomButtonPress = useNativeHandler(
    onCustomButtonPress,
    copy<NativeIdEvent>
  );
  const handleAttachmentPress = useNativeHandler(
    onAttachmentPress,
    copy<NativeAttachmentEvent>
  );
  const handlePictureInPictureChange = useNativeHandler(
    onPictureInPictureChange,
    copy<NativePictureInPictureEvent>
  );

  const fullscreenHandlers = useLatest({
    onFullscreenChange,
    onFullscreenPlayerDidPresent,
    onFullscreenPlayerDidDismiss,
  });
  const handleFullscreenChange = useCallback(
    ({ nativeEvent }: NativeSyntheticEvent<NativeFullscreenEvent>) => {
      const handlers = fullscreenHandlers.current;
      handlers.onFullscreenChange?.({ isFullscreen: nativeEvent.isFullscreen });
      if (nativeEvent.isFullscreen) {
        handlers.onFullscreenPlayerDidPresent?.();
      } else {
        handlers.onFullscreenPlayerDidDismiss?.();
      }
    },
    [fullscreenHandlers]
  );

  const nativePlaylist = useMemo(
    () =>
      (playlist ?? []).map((item) => ({
        id: item.id,
        title: item.title,
        duration: item.duration ?? 0,
        posterUrl: item.posterUrl ?? '',
        shareUrl: item.shareUrl ?? '',
      })),
    [playlist]
  );

  return (
    <NativeKinescopeVideoView
      {...rest}
      ref={nativeRef}
      videoId={nativeVideoId}
      drmAuthToken={drmAuthToken ?? ''}
      referer={referer ?? ''}
      externalId={externalId ?? ''}
      paused={paused}
      muted={muted}
      volume={Math.min(1, Math.max(0, volume))}
      rate={rate}
      repeat={repeat}
      quality={quality}
      textTrack={normalizeTextTrack(textTrack)}
      startTime={startTime ?? -1}
      preload={normalizePreload(preload)}
      controls={controls}
      showFullscreenButton={showFullscreenButton}
      pictureInPicture={pictureInPicture}
      accentColor={accentColor}
      doNotTrack={doNotTrack}
      autopause={autopause}
      playInBackground={playInBackground}
      progressUpdateInterval={progressUpdateInterval}
      offline={offline}
      background={background}
      autofocus={autofocus}
      showHeader={showHeader}
      transparent={transparent}
      showDefaultPoster={showDefaultPoster}
      resizeMode={resizeMode}
      showPlaybackRate={showPlaybackRate}
      showSettingsButton={showSettingsButton}
      showSeekBar={showSeekBar}
      showDuration={showDuration}
      showPlayPauseButton={showPlayPauseButton}
      showChaptersButton={showChaptersButton}
      showSubtitlesButton={showSubtitlesButton}
      showAttachments={showAttachments}
      keepScreenOn={keepScreenOn}
      showLiveAwaitingCover={showLiveAwaitingCover}
      defaultPosterUri={imageUri(defaultPoster)}
      liveAwaitingCoverUri={imageUri(liveAwaitingCover)}
      fullscreenOnRotate={fullscreenOnRotate}
      keyboardShortcuts={keyboardShortcuts}
      videoScale={videoScale}
      airPlay={airPlay}
      cast={cast}
      nowPlaying={nowPlaying}
      maxVideoHeight={maxVideoHeight}
      audioTrack={audioTrack ?? -1}
      playlist={nativePlaylist}
      playlistItemId={playlistItemId ?? ''}
      customButtons={customButtons ?? EMPTY_BUTTONS}
      onLoadStart={handleLoadStart}
      onLoad={handleLoad}
      onProgress={handleProgress}
      onSeek={handleSeek}
      onEnd={handleEnd}
      onError={handleError}
      onBuffer={handleBuffer}
      onPlaybackStateChanged={handlePlaybackStateChanged}
      onQualityChange={handleQualityChange}
      onFullscreenChange={handleFullscreenChange}
      onPlaylistItemSelect={handlePlaylistItemSelect}
      onCustomButtonPress={handleCustomButtonPress}
      onAttachmentPress={handleAttachmentPress}
      onPictureInPictureChange={handlePictureInPictureChange}
    />
  );
}

export default forwardRef(KinescopeVideo);
