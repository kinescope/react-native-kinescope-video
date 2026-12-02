import { createRef } from 'react';
import { act, render } from '@testing-library/react-native';
import {
  afterEach,
  beforeEach,
  describe,
  expect,
  it,
  jest,
} from '@jest/globals';
import KinescopeVideo from '../KinescopeVideo';
import type { KinescopeVideoRef } from '../types';

const mockNative: { props: any; ref: object } = {
  props: null,
  ref: { native: true },
};

jest.mock('../KinescopeVideoViewNativeComponent', () => {
  const React = require('react');
  const NativeView = React.forwardRef((props: any, ref: any) => {
    React.useImperativeHandle(ref, () => mockNative.ref);
    mockNative.props = props;
    return null;
  });
  return {
    __esModule: true,
    default: NativeView,
    Commands: {
      play: jest.fn(),
      pause: jest.fn(),
      seek: jest.fn(),
      seekBy: jest.fn(),
      enterFullscreen: jest.fn(),
      exitFullscreen: jest.fn(),
    },
  };
});

const { Commands } = jest.requireMock(
  '../KinescopeVideoViewNativeComponent'
) as {
  Commands: Record<string, jest.Mock>;
};

const VIDEO_ID = '4CCHqgs4MkL33akyL7jJtS';

const manifestJson = {
  id: 'uuid',
  type: 'vod',
  workspace_id: 'w',
  project_id: 'p',
  folder_id: null,
  title: 'Title',
  duration: 100,
  poster: { url: 'https://poster' },
  chapters: { items: [{ time: 35000, title: 'Chapter' }] },
  subtitles: [
    { id: 's', description: 'English', language: 'en', url: 'https://sub' },
  ],
  quality_map: [{ name: '720p', label: '720p', height: 720 }],
};

let fetchMock: jest.Mock<any>;

beforeEach(() => {
  jest.clearAllMocks();
  mockNative.props = null;
  fetchMock = jest.fn(async () => ({
    ok: true,
    status: 200,
    json: async () => manifestJson,
  }));
  (globalThis as any).fetch = fetchMock;
});

afterEach(() => {
  delete (globalThis as any).fetch;
});

const nativeEvent = <T,>(data: T) => ({ nativeEvent: data }) as any;

describe('props', () => {
  it('sends the documented defaults', async () => {
    await render(<KinescopeVideo videoId={VIDEO_ID} />);
    expect(mockNative.props).toMatchObject({
      videoId: VIDEO_ID,
      drmAuthToken: '',
      referer: '',
      externalId: '',
      paused: false,
      muted: false,
      volume: 1,
      rate: 1,
      repeat: false,
      quality: 'auto',
      textTrack: '',
      startTime: -1,
      preload: 'metadata',
      controls: true,
      showFullscreenButton: true,
      pictureInPicture: true,
      accentColor: undefined,
      doNotTrack: false,
      autopause: false,
      playInBackground: false,
      progressUpdateInterval: 250,
      offline: false,
      background: false,
      autofocus: false,
      showHeader: true,
      transparent: false,
      showDefaultPoster: true,
      resizeMode: 'contain',
      showPlaybackRate: true,
      showSettingsButton: true,
      showSeekBar: true,
      showDuration: true,
      showPlayPauseButton: true,
      showChaptersButton: true,
      showSubtitlesButton: true,
      showAttachments: true,
      keepScreenOn: false,
      showLiveAwaitingCover: true,
      defaultPosterUri: '',
      liveAwaitingCoverUri: '',
      fullscreenOnRotate: false,
      keyboardShortcuts: true,
      videoScale: true,
      airPlay: true,
      cast: false,
      nowPlaying: false,
      maxVideoHeight: 0,
      audioTrack: -1,
      playlist: [],
      playlistItemId: '',
      customButtons: [],
    });
  });

  it.each([
    ['drmAuthToken', 'token'],
    ['referer', 'https://site/'],
    ['externalId', 'user-1'],
    ['paused', true],
    ['muted', true],
    ['rate', 1.5],
    ['repeat', true],
    ['quality', '720p'],
    ['controls', false],
    ['showFullscreenButton', false],
    ['pictureInPicture', false],
    ['accentColor', '#ff0000'],
    ['doNotTrack', true],
    ['autopause', true],
    ['playInBackground', true],
    ['progressUpdateInterval', 1000],
    ['offline', true],
    ['background', true],
    ['autofocus', true],
    ['showHeader', false],
    ['transparent', true],
    ['showDefaultPoster', false],
    ['resizeMode', 'cover'],
    ['showPlaybackRate', false],
    ['showSettingsButton', false],
    ['showSeekBar', false],
    ['showDuration', false],
    ['showPlayPauseButton', false],
    ['showChaptersButton', false],
    ['showSubtitlesButton', false],
    ['showAttachments', false],
    ['keepScreenOn', true],
    ['showLiveAwaitingCover', false],
    ['fullscreenOnRotate', true],
    ['keyboardShortcuts', false],
    ['videoScale', false],
    ['airPlay', false],
    ['cast', true],
    ['nowPlaying', true],
    ['maxVideoHeight', 480],
    ['audioTrack', 1],
    ['playlistItemId', 'b'],
    ['startTime', 30],
  ])('passes %s', async (name, value) => {
    await render(<KinescopeVideo videoId={VIDEO_ID} {...{ [name]: value }} />);
    expect(mockNative.props[name]).toEqual(value);
  });

  it('passes poster images as URIs', async () => {
    await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        defaultPoster={{ uri: 'https://example.com/poster.png' }}
        liveAwaitingCover={{ uri: 'file:///app/cover.png' }}
      />
    );
    expect(mockNative.props.defaultPosterUri).toBe(
      'https://example.com/poster.png'
    );
    expect(mockNative.props.liveAwaitingCoverUri).toBe('file:///app/cover.png');
  });

  it('parses a Kinescope link into the video id', async () => {
    await render(
      <KinescopeVideo videoId={`https://kinescope.io/embed/${VIDEO_ID}?t=10`} />
    );
    expect(mockNative.props.videoId).toBe(VIDEO_ID);
  });

  it.each([
    [null, 'off'],
    [undefined, ''],
    ['English', 'English'],
  ])('maps textTrack %p to %p', async (textTrack, expected) => {
    await render(<KinescopeVideo videoId={VIDEO_ID} textTrack={textTrack} />);
    expect(mockNative.props.textTrack).toBe(expected);
  });

  it.each([
    [true, 'auto'],
    [false, 'metadata'],
    [undefined, 'metadata'],
    ['none', 'none'],
    ['auto', 'auto'],
  ] as const)('maps preload %p to %p', async (preload, expected) => {
    await render(<KinescopeVideo videoId={VIDEO_ID} preload={preload} />);
    expect(mockNative.props.preload).toBe(expected);
  });

  it.each([
    [2, 1],
    [-1, 0],
    [0.4, 0.4],
  ])('clamps volume %p to %p', async (volume, expected) => {
    await render(<KinescopeVideo videoId={VIDEO_ID} volume={volume} />);
    expect(mockNative.props.volume).toBe(expected);
  });

  it('fills the optional playlist fields', async () => {
    await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        playlist={[
          { id: 'a', title: 'A' },
          { id: 'b', title: 'B', duration: 12, posterUrl: 'p', shareUrl: 's' },
        ]}
      />
    );
    expect(mockNative.props.playlist).toEqual([
      { id: 'a', title: 'A', duration: 0, posterUrl: '', shareUrl: '' },
      { id: 'b', title: 'B', duration: 12, posterUrl: 'p', shareUrl: 's' },
    ]);
  });

  it('passes custom buttons', async () => {
    const buttons = [
      { id: 'share', iosIcon: 'square.and.arrow.up', androidIcon: 'ic_share' },
    ];
    await render(<KinescopeVideo videoId={VIDEO_ID} customButtons={buttons} />);
    expect(mockNative.props.customButtons).toEqual(buttons);
  });

  it('passes View props and style', async () => {
    await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        style={{ height: 100 }}
        testID="player"
      />
    );
    expect(mockNative.props.style).toEqual({ height: 100 });
    expect(mockNative.props.testID).toBe('player');
  });
});

describe('events', () => {
  it('maps onLoad', async () => {
    const onLoad = jest.fn();
    await render(<KinescopeVideo videoId={VIDEO_ID} onLoad={onLoad} />);
    mockNative.props.onLoad(
      nativeEvent({
        duration: 10,
        currentTime: 1,
        naturalWidth: 1280,
        naturalHeight: 720,
        qualities: ['auto', '720p'],
        subtitles: ['English'],
        audioTracks: ['Russian', 'English'],
      })
    );
    expect(onLoad).toHaveBeenCalledWith({
      duration: 10,
      currentTime: 1,
      naturalSize: { width: 1280, height: 720 },
      qualities: ['auto', '720p'],
      subtitles: ['English'],
      audioTracks: ['Russian', 'English'],
    });
  });

  it('maps onError', async () => {
    const onError = jest.fn();
    await render(<KinescopeVideo videoId={VIDEO_ID} onError={onError} />);
    mockNative.props.onError(
      nativeEvent({ message: 'boom', code: 'LOAD_FAILED' })
    );
    expect(onError).toHaveBeenCalledWith({
      error: { message: 'boom', code: 'LOAD_FAILED' },
    });
  });

  it.each([
    [
      'onProgress',
      { currentTime: 1, playableDuration: 2, seekableDuration: 3 },
    ],
    ['onSeek', { currentTime: 5, seekTime: 5 }],
    ['onBuffer', { isBuffering: true }],
    ['onPlaybackStateChanged', { isPlaying: true }],
    ['onQualityChange', { quality: '720p' }],
    ['onPlaylistItemSelect', { id: 'b' }],
    ['onCustomButtonPress', { id: 'share' }],
    ['onAttachmentPress', { id: 'a', title: 'T', url: 'u', filename: 'f.pdf' }],
    ['onPictureInPictureChange', { isActive: true }],
  ])('passes %s', async (name, payload) => {
    const handler = jest.fn();
    await render(
      <KinescopeVideo videoId={VIDEO_ID} {...{ [name]: handler }} />
    );
    mockNative.props[name](nativeEvent(payload));
    expect(handler).toHaveBeenCalledWith(payload);
  });

  it.each(['onLoadStart', 'onEnd'])(
    'calls %s without arguments',
    async (name) => {
      const handler = jest.fn();
      await render(
        <KinescopeVideo videoId={VIDEO_ID} {...{ [name]: handler }} />
      );
      mockNative.props[name](nativeEvent({}));
      expect(handler).toHaveBeenCalledWith(undefined);
    }
  );

  it('maps onFullscreenChange and the legacy fullscreen events', async () => {
    const onFullscreenChange = jest.fn();
    const onFullscreenPlayerDidPresent = jest.fn();
    const onFullscreenPlayerDidDismiss = jest.fn();
    await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        onFullscreenChange={onFullscreenChange}
        onFullscreenPlayerDidPresent={onFullscreenPlayerDidPresent}
        onFullscreenPlayerDidDismiss={onFullscreenPlayerDidDismiss}
      />
    );
    mockNative.props.onFullscreenChange(nativeEvent({ isFullscreen: true }));
    mockNative.props.onFullscreenChange(nativeEvent({ isFullscreen: false }));
    expect(onFullscreenChange.mock.calls).toEqual([
      [{ isFullscreen: true }],
      [{ isFullscreen: false }],
    ]);
    expect(onFullscreenPlayerDidPresent).toHaveBeenCalledTimes(1);
    expect(onFullscreenPlayerDidDismiss).toHaveBeenCalledTimes(1);
  });

  it('does not subscribe to events without handlers', async () => {
    await render(<KinescopeVideo videoId={VIDEO_ID} />);
    expect(mockNative.props.onProgress).toBeUndefined();
    expect(mockNative.props.onLoad).toBeUndefined();
  });

  it('uses the latest handler without a new subscription', async () => {
    const first = jest.fn();
    const second = jest.fn();
    const { rerender } = await render(
      <KinescopeVideo videoId={VIDEO_ID} onEnd={first} />
    );
    const subscription = mockNative.props.onEnd;
    await rerender(<KinescopeVideo videoId={VIDEO_ID} onEnd={second} />);
    expect(mockNative.props.onEnd).toBe(subscription);
    mockNative.props.onEnd(nativeEvent({}));
    expect(first).not.toHaveBeenCalled();
    expect(second).toHaveBeenCalled();
  });
});

describe('ref', () => {
  const renderWithRef = async () => {
    const ref = createRef<KinescopeVideoRef>();
    await render(<KinescopeVideo ref={ref} videoId={VIDEO_ID} />);
    return ref.current!;
  };

  it.each([
    ['play', 'play'],
    ['resume', 'play'],
    ['pause', 'pause'],
    ['enterFullscreen', 'enterFullscreen'],
    ['presentFullscreenPlayer', 'enterFullscreen'],
    ['exitFullscreen', 'exitFullscreen'],
    ['dismissFullscreenPlayer', 'exitFullscreen'],
  ] as const)('%s calls the %s command', async (method, command) => {
    ((await renderWithRef())[method] as () => void)();
    expect(Commands[command]).toHaveBeenCalledWith(mockNative.ref);
  });

  it('seek clamps to 0 and ignores non-finite values', async () => {
    const player = await renderWithRef();
    player.seek(30);
    player.seek(-5);
    player.seek(Number.NaN);
    expect(Commands.seek!.mock.calls).toEqual([
      [mockNative.ref, 30],
      [mockNative.ref, 0],
    ]);
  });

  it('seekBy passes the offset', async () => {
    const player = await renderWithRef();
    player.seekBy(-10);
    player.seekBy(Number.POSITIVE_INFINITY);
    expect(Commands.seekBy!.mock.calls).toEqual([[mockNative.ref, -10]]);
  });
});

describe('manifest events', () => {
  const flush = () =>
    act(async () => {
      await new Promise<void>((resolve) => setTimeout(() => resolve(), 0));
    });

  it('does not request the manifest without manifest handlers', async () => {
    await render(<KinescopeVideo videoId={VIDEO_ID} />);
    await flush();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('loads the manifest with the player referer and token', async () => {
    const onManifestLoadStart = jest.fn();
    const onManifestLoad = jest.fn();
    await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        referer="https://site/"
        drmAuthToken="t k"
        onManifestLoadStart={onManifestLoadStart}
        onManifestLoad={onManifestLoad}
      />
    );
    await flush();
    expect(onManifestLoadStart).toHaveBeenCalled();
    const [url, init] = fetchMock.mock.calls[0] as [string, any];
    expect(url).toBe(
      `https://kinescope.io/${VIDEO_ID}.json?drmauthtoken=t%20k`
    );
    expect(init.headers.Referer).toBe('https://site/');
    expect(onManifestLoad).toHaveBeenCalledWith(
      expect.objectContaining({
        title: 'Title',
        chapters: [{ time: 35, title: 'Chapter' }],
      })
    );
  });

  it('reports a failed manifest request', async () => {
    fetchMock.mockImplementation(async () => ({
      ok: false,
      status: 404,
      json: async () => ({}),
    }));
    const onManifestError = jest.fn();
    await render(
      <KinescopeVideo videoId={VIDEO_ID} onManifestError={onManifestError} />
    );
    await flush();
    expect(onManifestError).toHaveBeenCalledWith(expect.any(Error));
  });

  it('requests the manifest again for a new token', async () => {
    const onManifestLoad = jest.fn();
    const { rerender } = await render(
      <KinescopeVideo
        videoId={VIDEO_ID}
        drmAuthToken="a"
        onManifestLoad={onManifestLoad}
      />
    );
    await flush();
    await rerender(
      <KinescopeVideo
        videoId={VIDEO_ID}
        drmAuthToken="b"
        onManifestLoad={onManifestLoad}
      />
    );
    await flush();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it('drops the response after unmount', async () => {
    let resolve: (value: unknown) => void = () => {};
    fetchMock.mockImplementation(() => new Promise((done) => (resolve = done)));
    const onManifestLoad = jest.fn();
    const { unmount } = await render(
      <KinescopeVideo videoId={VIDEO_ID} onManifestLoad={onManifestLoad} />
    );
    await unmount();
    resolve({ ok: true, status: 200, json: async () => manifestJson });
    await flush();
    expect(onManifestLoad).not.toHaveBeenCalled();
  });
});
