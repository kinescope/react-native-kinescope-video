import {
  KinescopeDownloads,
  getVideo,
} from '@kinescope/react-native-kinescope-video';
import {
  LIVE,
  LONG,
  SHORT,
  Skip,
  expect,
  sleep,
  type Harness,
} from './harness';

/** Downloads and offline playback. */
export async function downloadTests({
  test,
  mountA,
  mountBoth,
  setPropsA,
  setPropsB,
  waitFor,
  waitForDownload,
  playing,
  events,
  downloads,
}: Harness) {
  setPropsA(null);
  await test('downloads: a live stream is rejected', async () => {
    const video = await getVideo(LIVE).catch(() => null);
    if (video?.type !== 'live') {
      throw new Skip(`the test stream is gone (${video?.type ?? 'not found'})`);
    }
    const error = await KinescopeDownloads.start(LIVE).then(
      () => undefined,
      (reason: { code?: string }) => reason
    );
    expect(
      error?.code === 'LIVE_NOT_DOWNLOADABLE',
      `code ${error?.code ?? 'none: the download started'}`
    );
  });

  await test('downloads: removeAll', async () => {
    await KinescopeDownloads.removeAll();
    await sleep(1500);
    const all = await KinescopeDownloads.getAll();
    expect(all.length === 0, `left ${all.length}`);
  });

  await test('offline without a download: NOT_DOWNLOADED', async () => {
    await mountA({ videoId: SHORT, offline: true, paused: false });
    const error = await waitFor('A.error');
    expect(error.data.error.code === 'NOT_DOWNLOADED', error.data.error.code);
    setPropsA(null);
  });

  let lowest = 0;
  await test('downloads: getQualities', async () => {
    const qualities = await KinescopeDownloads.getQualities(SHORT);
    expect(qualities.length > 0, 'no qualities');
    lowest = qualities[qualities.length - 1]!.height;
    return qualities.map((quality) => quality.name).join(', ');
  });

  await test('downloads: start, progress, completed', async () => {
    downloads.current = [];
    await KinescopeDownloads.start(SHORT, { height: lowest });
    const done = await waitForDownload(SHORT, 'completed');
    const progress = downloads.current.filter(
      (item) => item.state === 'downloading'
    ).length;
    expect(done.title.length > 0, 'no title');
    return `${progress} progress events, "${done.title.slice(0, 20)}"`;
  });

  await test('downloads: getAll, get, isDownloaded', async () => {
    const all = await KinescopeDownloads.getAll();
    expect(
      all.some((item) => item.videoId === SHORT && item.state === 'completed'),
      'not in getAll'
    );
    expect((await KinescopeDownloads.get(SHORT))?.progress === 1, 'get');
    expect(await KinescopeDownloads.isDownloaded(SHORT), 'isDownloaded');
  });

  await test('offline playback', async () => {
    await mountA({ videoId: SHORT, offline: true, paused: false });
    await waitFor('A.load', () => true, 20000);
    await waitFor('A.playbackState', (data) => data.isPlaying, 20000);
    setPropsA(null);
  });

  await test('offline + link as videoId', async () => {
    await mountA({
      videoId: `https://kinescope.io/${SHORT}`,
      offline: true,
      paused: false,
    });
    await waitFor('A.playbackState', (data) => data.isPlaying, 20000);
    setPropsA(null);
  });

  await test('offline and online players together', async () => {
    await mountBoth(
      { videoId: SHORT, offline: true, paused: false, muted: true },
      { videoId: LONG, paused: false, muted: true }
    );
    await playing('A');
    await playing('B');
    await sleep(2000);
    expect(
      !events.current.some((event) => event.name.endsWith('.error')),
      'error'
    );
    setPropsA(null);
    setPropsB(null);
  });

  await test('downloads: remove', async () => {
    expect(await KinescopeDownloads.remove(SHORT), 'remove returned false');
    await sleep(1500);
    expect(!(await KinescopeDownloads.isDownloaded(SHORT)), 'still downloaded');
  });

  await test('downloads: pause, resume', async () => {
    downloads.current = [];
    await KinescopeDownloads.start(LONG, { height: 360 });
    await waitForDownload(LONG, 'downloading', 30000);
    await KinescopeDownloads.pause(LONG);
    await waitForDownload(LONG, 'paused', 10000);
    await KinescopeDownloads.resume(LONG);
    const resumed = Date.now();
    while (Date.now() - resumed < 15000) {
      const item = await KinescopeDownloads.get(LONG);
      if (item && item.state !== 'paused') {
        break;
      }
      await sleep(300);
    }
    const item = await KinescopeDownloads.get(LONG);
    expect(item && item.state !== 'paused', `state ${item?.state}`);
    return `${item?.state} ${Math.round((item?.progress ?? 0) * 100)}%`;
  });

  await test('downloads: removeAll while downloading', async () => {
    await KinescopeDownloads.removeAll();
    await sleep(2000);
    const all = await KinescopeDownloads.getAll();
    expect(all.length === 0, `left ${all.map((item) => item.state)}`);
  });
}
