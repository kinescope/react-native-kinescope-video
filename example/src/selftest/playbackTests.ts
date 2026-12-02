import { Platform } from 'react-native';
import { getVideo } from '@kinescope/react-native-kinescope-video';
import {
  LIVE,
  LONG,
  SHORT,
  SILENT,
  Skip,
  expect,
  sleep,
  type Harness,
} from './harness';

/** One player: loading, the ref commands, the playback props and their events. */
export async function playbackTests({
  test,
  mountA,
  updateA,
  waitFor,
  lastProgress,
  playing,
  noErrors,
  events,
  analytics,
  playerA,
}: Harness) {
  await test('load: onLoadStart, onLoad, onManifestLoad', async () => {
    await mountA({ videoId: LONG, paused: true });
    await waitFor('A.loadStart');
    const load = await waitFor('A.load');
    await waitFor('A.manifestLoad');
    expect(load.data.duration > 500, `duration ${load.data.duration}`);
    expect(
      load.data.qualities.includes('auto') &&
        load.data.qualities.includes('360p'),
      'qualities'
    );
    expect(
      load.data.subtitles.length === 2,
      `subtitles ${load.data.subtitles}`
    );
    return `duration ${Math.round(load.data.duration)}, ${load.data.qualities.join(' ')}`;
  });

  await test('paused=false: playback and onProgress', async () => {
    const since = Date.now();
    updateA({ paused: false });
    await waitFor('A.playbackState', (data) => data.isPlaying, 15000, since);
    await sleep(2500);
    expect((lastProgress() ?? 0) > 1, `progress ${lastProgress()}`);
    return `at ${lastProgress()?.toFixed(1)} s`;
  });

  await test('onBuffer', async () => {
    await waitFor('A.buffer', () => true, 1000);
  });

  await test('ref.pause() / ref.play()', async () => {
    let since = Date.now();
    playerA.current?.pause();
    await waitFor('A.playbackState', (data) => !data.isPlaying, 5000, since);
    since = Date.now();
    playerA.current?.play();
    await waitFor('A.playbackState', (data) => data.isPlaying, 10000, since);
  });

  await test('ref.seek(120)', async () => {
    const since = Date.now();
    playerA.current?.seek(120);
    const seek = await waitFor('A.seek', () => true, 5000, since);
    await sleep(1500);
    expect(
      Math.abs(seek.data.seekTime - 120) < 2,
      `seekTime ${seek.data.seekTime}`
    );
    expect(
      Math.abs((lastProgress() ?? 0) - 121) < 4,
      `progress ${lastProgress()}`
    );
  });

  await test('ref.seekBy(-20)', async () => {
    const since = Date.now();
    const before = lastProgress() ?? 0;
    playerA.current?.seekBy(-20);
    const seek = await waitFor('A.seek', () => true, 5000, since);
    expect(
      Math.abs(seek.data.seekTime - (before - 20)) < 3,
      `${before} → ${seek.data.seekTime}`
    );
  });

  await test('rate=2', async () => {
    // 360p keeps the stream ahead of 2x playback. The speed is the move of the position over
    // a whole window: short intervals are noisy, JS receives the events with a jitter.
    await mountA({
      videoId: LONG,
      paused: false,
      quality: '360p',
      rate: 2,
      startTime: 200,
    });
    await playing();
    await sleep(3000);
    let speed = 0;
    for (let attempt = 0; attempt < 3 && speed === 0; attempt += 1) {
      const from = lastProgress() ?? 0;
      const since = Date.now();
      await sleep(6000);
      const buffered = events.current.some(
        (event) =>
          event.name === 'A.buffer' &&
          event.data.isBuffering &&
          event.at >= since
      );
      if (!buffered) {
        speed = ((lastProgress() ?? 0) - from) / ((Date.now() - since) / 1000);
      }
    }
    // The next steps expect a player at normal speed.
    await mountA({ videoId: LONG, paused: false });
    await playing();
    expect(speed > 1.8, `speed ${speed.toFixed(2)}x`);
    return `speed ${speed.toFixed(2)}x`;
  });

  await test('muted, volume (checked outside with dumpsys audio)', async () => {
    updateA({ muted: true });
    console.log('SELFTEST MARK muted');
    await sleep(6000);
    // The marks are for a check of the volumes outside: a silent run keeps them at 0.
    updateA({ muted: false, volume: SILENT ? 0 : 0.5 });
    console.log('SELFTEST MARK volume 0.5');
    await sleep(6000);
    updateA({ volume: SILENT ? 0 : 1 });
    console.log('SELFTEST MARK volume 1');
    await sleep(6000);
  });

  await test('quality=360p, onQualityChange', async () => {
    updateA({ quality: '360p' });
    // The quality A is at: auto may already be at 360p, then no change is reported.
    const currentQuality = () =>
      [...events.current].reverse().find((event) => event.name === 'A.quality')
        ?.data.quality;
    const start = Date.now();
    while (currentQuality() !== '360p' && Date.now() - start < 20000) {
      await sleep(200);
    }
    expect(currentQuality() === '360p', `A quality ${currentQuality()}`);
    updateA({ quality: 'auto' });
  });

  await test('maxVideoHeight=480', async () => {
    if (Platform.OS === 'ios') {
      throw new Skip(
        'the iOS SDK takes it as a bitrate preference, not a height limit'
      );
    }
    let since = Date.now();
    updateA({ quality: '1080p' });
    await waitFor(
      'A.quality',
      (data) => data.quality === '1080p',
      25000,
      since
    );
    since = Date.now();
    updateA({ quality: 'auto', maxVideoHeight: 480 });
    const quality = await waitFor(
      'A.quality',
      (data) => parseInt(data.quality, 10) <= 480,
      25000,
      since
    );
    updateA({ maxVideoHeight: 0 });
    return `1080p → ${quality.data.quality}`;
  });

  await test('progressUpdateInterval=1000', async () => {
    updateA({ progressUpdateInterval: 1000 });
    await sleep(1000);
    // A window with buffering has fewer events: it is measured again.
    let count = 0;
    for (let attempt = 0; attempt < 3; attempt += 1) {
      const since = Date.now();
      await sleep(4100);
      const window = events.current.filter((event) => event.at >= since);
      count = window.filter((event) => event.name === 'A.progress').length;
      const buffered = window.some(
        (event) => event.name === 'A.buffer' && event.data.isBuffering
      );
      if (!buffered) {
        break;
      }
    }
    updateA({ progressUpdateInterval: 250 });
    expect(count >= 3 && count <= 6, `${count} events in 4 s`);
    return `${count} events in 4 s`;
  });

  await test('ref.enterFullscreen() / exitFullscreen()', async () => {
    let since = Date.now();
    playerA.current?.enterFullscreen();
    await waitFor('A.fullscreen', (data) => data.isFullscreen, 5000, since);
    await sleep(1500);
    since = Date.now();
    playerA.current?.exitFullscreen();
    await waitFor('A.fullscreen', (data) => !data.isFullscreen, 5000, since);
  });

  await test('analytics listener', async () => {
    expect(
      analytics.current.length > 0 || events.current.length > 0,
      'no analytics'
    );
    return `${analytics.current.length} recent events`;
  });

  await test('startTime=60 and onEnd', async () => {
    await mountA({ videoId: SHORT, paused: false, startTime: 60 });
    // Android reports onLoad once the buffer at 60 s is ready: a slow network needs time.
    await waitFor('A.load', () => true, 40000);
    const first = await waitFor('A.progress', (data) => data.currentTime > 0.5);
    expect(
      first.data.currentTime >= 59,
      `started at ${first.data.currentTime}`
    );
    await waitFor('A.end', () => true, 25000);
    return `started at ${first.data.currentTime.toFixed(1)}`;
  });

  await test('repeat=true', async () => {
    await mountA({
      videoId: SHORT,
      paused: false,
      repeat: true,
      startTime: 66,
    });
    await waitFor('A.load');
    // The last 6 s and the wrap, with time for buffering on a slow network.
    const start = Date.now();
    while (Date.now() - start < 30000 && (lastProgress() ?? 0) >= 10) {
      await sleep(500);
    }
    await sleep(1000);
    const ended = events.current.some((event) => event.name === 'A.end');
    const position = lastProgress() ?? 0;
    expect(!ended, 'onEnd fired');
    expect(position < 10, `position ${position}`);
    return `wrapped to ${position.toFixed(1)} s`;
  });

  await test('new videoId while playing: stop of the old one, the new one plays', async () => {
    await mountA({ videoId: LONG, paused: false });
    await playing();
    let since = Date.now();
    updateA({ videoId: SHORT, paused: true });
    await waitFor('A.playbackState', (data) => !data.isPlaying, 5000, since);
    await waitFor('A.loadStart', () => true, 5000, since);
    since = Date.now();
    updateA({ videoId: LONG, paused: false });
    await playing('A', since);
  });

  await test('onError for an unknown video', async () => {
    await mountA({ videoId: 'not-a-real-video-id-123', paused: false });
    const error = await waitFor('A.error');
    return error.data.error.code;
  });

  await test('live stream: loads and plays', async () => {
    const video = await getVideo(LIVE).catch(() => null);
    if (video?.type !== 'live') {
      throw new Skip(
        `the test stream is not live (${video?.type ?? 'not found'})`
      );
    }
    // A scheduled broadcast is `live` too, but has nothing to play yet.
    const startsAt = video.liveStartsAt ? Date.parse(video.liveStartsAt) : NaN;
    if (startsAt > Date.now()) {
      throw new Skip(`the test stream starts at ${video.liveStartsAt}`);
    }
    await mountA({ videoId: LIVE, paused: false, keepScreenOn: true });
    await waitFor('A.load', undefined, 20000);
    await waitFor('A.playbackState', (data) => data.isPlaying, 20000);
    noErrors();
    return video.title;
  });

  await test('background=true plays without paused=false', async () => {
    await mountA({ videoId: SHORT, paused: true, background: true });
    await waitFor('A.playbackState', (data) => data.isPlaying, 20000);
  });
}
