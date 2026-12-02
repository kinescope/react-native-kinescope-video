import { beforeEach, describe, expect, it, jest } from '@jest/globals';

jest.mock('../NativeKinescopeModule', () => ({
  __esModule: true,
  default: {
    getDownloadQualities: jest.fn(),
    startDownload: jest.fn(async () => undefined),
    pauseDownload: jest.fn(async () => undefined),
    resumeDownload: jest.fn(async () => undefined),
    removeDownload: jest.fn(async () => true),
    removeAllDownloads: jest.fn(async () => undefined),
    getDownloads: jest.fn(),
    onDownloadChange: jest.fn(() => ({ remove: jest.fn() })),
  },
}));

const native = jest.requireMock('../NativeKinescopeModule') as {
  default: Record<string, jest.Mock<any>>;
};
const { KinescopeDownloads } =
  require('../downloads') as typeof import('../downloads');

const ID = '4CCHqgs4MkL33akyL7jJtS';
const LINK = `https://kinescope.io/embed/${ID}`;

const nativeDownload = (patch: object = {}) => ({
  videoId: ID,
  state: 'completed',
  progress: 1,
  bytesDownloaded: 2048,
  title: 'Title',
  duration: 72,
  posterUrl: '',
  height: 480,
  error: '',
  ...patch,
});

const manifest = (type: string) =>
  jest.fn(async () => ({
    ok: true,
    status: 200,
    json: async () => ({ id: 'x', type, title: 'Title' }),
  }));

beforeEach(() => {
  jest.clearAllMocks();
  (globalThis as any).fetch = manifest('vod');
});

describe('KinescopeDownloads', () => {
  it('turns down a live stream before the native call', async () => {
    (globalThis as any).fetch = manifest('live');
    await expect(KinescopeDownloads.start(ID)).rejects.toMatchObject({
      code: 'LIVE_NOT_DOWNLOADABLE',
    });
    await expect(KinescopeDownloads.getQualities(ID)).rejects.toMatchObject({
      code: 'LIVE_NOT_DOWNLOADABLE',
    });
    expect(native.default.startDownload).not.toHaveBeenCalled();
    expect(native.default.getDownloadQualities).not.toHaveBeenCalled();
  });

  it('leaves the error to the native side when the metadata does not load', async () => {
    (globalThis as any).fetch = jest.fn(async () => {
      throw new Error('offline');
    });
    await KinescopeDownloads.start(ID);
    expect(native.default.startDownload).toHaveBeenCalled();
  });

  it('getQualities parses the id and maps the result', async () => {
    native.default.getDownloadQualities!.mockImplementation(async () => [
      { name: '720p', height: 720 },
      { name: '360p', height: 360 },
    ]);
    const qualities = await KinescopeDownloads.getQualities(LINK, {
      drmAuthToken: 't',
    });
    expect(native.default.getDownloadQualities).toHaveBeenCalledWith(ID, 't');
    expect(qualities).toEqual([
      { name: '720p', height: 720 },
      { name: '360p', height: 360 },
    ]);
  });

  it('getQualities sends an empty token by default', async () => {
    native.default.getDownloadQualities!.mockImplementation(async () => []);
    await KinescopeDownloads.getQualities(ID);
    expect(native.default.getDownloadQualities).toHaveBeenCalledWith(ID, '');
  });

  it('start sends height 0 and an empty token by default', async () => {
    await KinescopeDownloads.start(LINK);
    expect(native.default.startDownload).toHaveBeenCalledWith(ID, {
      height: 0,
      drmAuthToken: '',
    });
  });

  it('start passes the options', async () => {
    await KinescopeDownloads.start(ID, { height: 720, drmAuthToken: 't' });
    expect(native.default.startDownload).toHaveBeenCalledWith(ID, {
      height: 720,
      drmAuthToken: 't',
    });
  });

  it.each([
    ['pause', 'pauseDownload'],
    ['resume', 'resumeDownload'],
    ['remove', 'removeDownload'],
  ] as const)('%s parses the id', async (method, nativeMethod) => {
    await KinescopeDownloads[method](LINK);
    expect(native.default[nativeMethod]).toHaveBeenCalledWith(ID);
  });

  it('remove returns the native result', async () => {
    native.default.removeDownload!.mockImplementation(async () => false);
    expect(await KinescopeDownloads.remove(ID)).toBe(false);
  });

  it('removeAll', async () => {
    await KinescopeDownloads.removeAll();
    expect(native.default.removeAllDownloads).toHaveBeenCalled();
  });

  it('getAll maps empty strings to undefined', async () => {
    native.default.getDownloads!.mockImplementation(async () => [
      nativeDownload(),
      nativeDownload({
        videoId: 'b',
        state: 'failed',
        posterUrl: 'https://p',
        error: 'Network error',
      }),
    ]);
    expect(await KinescopeDownloads.getAll()).toEqual([
      {
        videoId: ID,
        state: 'completed',
        progress: 1,
        bytesDownloaded: 2048,
        title: 'Title',
        duration: 72,
        posterUrl: undefined,
        height: 480,
        error: undefined,
      },
      expect.objectContaining({
        videoId: 'b',
        state: 'failed',
        posterUrl: 'https://p',
        error: 'Network error',
      }),
    ]);
  });

  it('get and isDownloaded find the video by a link', async () => {
    native.default.getDownloads!.mockImplementation(async () => [
      nativeDownload(),
    ]);
    expect((await KinescopeDownloads.get(LINK))?.videoId).toBe(ID);
    expect(await KinescopeDownloads.isDownloaded(LINK)).toBe(true);
    expect(await KinescopeDownloads.get('other')).toBeUndefined();
  });

  it('isDownloaded is false while downloading', async () => {
    native.default.getDownloads!.mockImplementation(async () => [
      nativeDownload({ state: 'downloading', progress: 0.5 }),
    ]);
    expect(await KinescopeDownloads.isDownloaded(ID)).toBe(false);
  });

  it('addListener maps the native events', () => {
    const listener = jest.fn();
    KinescopeDownloads.addListener(listener);
    const nativeListener = native.default.onDownloadChange!.mock
      .calls[0]![0] as (value: object) => void;
    nativeListener(
      nativeDownload({ state: 'downloading', progress: 0.25, posterUrl: '' })
    );
    expect(listener).toHaveBeenCalledWith(
      expect.objectContaining({
        state: 'downloading',
        progress: 0.25,
        posterUrl: undefined,
      })
    );
  });
});
