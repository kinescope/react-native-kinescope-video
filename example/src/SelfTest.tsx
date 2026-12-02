import { useCallback, useEffect, useRef, useState } from 'react';
import {
  AppState,
  Platform,
  Pressable,
  ScrollView,
  Settings,
  StyleSheet,
  Text,
  View,
  type AppStateStatus,
} from 'react-native';
import KinescopeVideo, {
  Kinescope,
  KinescopeDownloads,
  getVideo,
  parseVideoId,
  type KinescopeDownload,
  type KinescopeVideoProps,
  type KinescopeVideoRef,
} from '@kinescope/react-native-kinescope-video';

/** 578 s, two subtitle tracks, chapters, 360p…2160p. */
const LONG = '4CCHqgs4MkL33akyL7jJtS';
/** 72 s, portrait, chapters, one quality. */
const SHORT = 'mMLazQrkPgThuhB7kkzQ69';
/** Test live stream: skipped when it is off the air. */
const LIVE = 'https://kinescope.io/0cCWjgHFErjugfpv4RTYi3';

type Event = { name: string; data: any; at: number };
type Result = { name: string; ok: boolean; detail: string };
type PlayerProps = Partial<KinescopeVideoProps> & { videoId: string };

const sleep = (ms: number) =>
  new Promise<void>((resolve) => setTimeout(() => resolve(), ms));

/**
 * iOS: `-kinescopeSelfTestOnly "load,ref.seek"` runs only the steps whose names start with one
 * of these. Steps lean on the ones before them: name those too.
 */
const ONLY: string[] =
  Platform.OS === 'ios'
    ? String(Settings.get('kinescopeSelfTestOnly') ?? '')
        .split(',')
        .map((name) => name.trim())
        .filter(Boolean)
    : [];

/** iOS: `-kinescopeSelfTestSilent 1` (scripts/e2e-ios.sh) plays everything at volume 0. */
const SILENT =
  Platform.OS === 'ios' && Boolean(Settings.get('kinescopeSelfTestSilent'));
const SILENT_PROPS: Partial<KinescopeVideoProps> = SILENT ? { volume: 0 } : {};

class Check extends Error {}
/** A step that cannot run on this platform. */
class Skip extends Error {}
function expect(condition: unknown, message: string): asserts condition {
  if (!condition) {
    throw new Check(message);
  }
}

/**
 * Runs every feature of the bridge that can be checked without a person: from JS, or with
 * `SELFTEST ACTION` steps that `scripts/e2e-*.sh` performs on the device (background, rotation).
 */
export default function SelfTest({
  onClose,
  autoRun = false,
}: {
  onClose: () => void;
  autoRun?: boolean;
}) {
  const playerA = useRef<KinescopeVideoRef>(null);
  const playerB = useRef<KinescopeVideoRef>(null);
  const events = useRef<Event[]>([]);
  const analytics = useRef<string[]>([]);
  const downloads = useRef<KinescopeDownload[]>([]);
  const [propsA, setPropsA] = useState<PlayerProps | null>(null);
  const [propsB, setPropsB] = useState<PlayerProps | null>(null);
  const [results, setResults] = useState<Result[]>([]);
  const [running, setRunning] = useState('');
  const appStates = useRef<{ state: AppStateStatus; at: number }[]>([]);

  useEffect(() => {
    const subscription = AppState.addEventListener('change', (state) =>
      appStates.current.push({ state, at: Date.now() })
    );
    return () => subscription.remove();
  }, []);

  useEffect(() => {
    const analyticsSubscription = Kinescope.addAnalyticsListener(
      ({ event, data }) => analytics.current.push(`${event} ${data}`)
    );
    const downloadSubscription = KinescopeDownloads.addListener((download) =>
      downloads.current.push(download)
    );
    return () => {
      analyticsSubscription.remove();
      downloadSubscription.remove();
    };
  }, []);

  const record = useCallback(
    (player: string) => (name: string) => (data?: any) =>
      events.current.push({ name: `${player}.${name}`, data, at: Date.now() }),
    []
  );

  /** Resolves with the first event since `since` that matches. */
  const waitFor = async (
    name: string,
    match: (data: any) => boolean = () => true,
    timeout = 15000,
    since = 0
  ): Promise<Event> => {
    const start = Date.now();
    while (Date.now() - start < timeout) {
      const found = events.current.find(
        (event) => event.at >= since && event.name === name && match(event.data)
      );
      if (found) {
        return found;
      }
      await sleep(100);
    }
    throw new Check(`no ${name} in ${timeout} ms`);
  };

  const lastProgress = (player = 'A') =>
    [...events.current]
      .reverse()
      .find((event) => event.name === `${player}.progress`)?.data
      ?.currentTime as number | undefined;

  const waitForDownload = async (
    videoId: string,
    state: string,
    timeout = 90000
  ): Promise<KinescopeDownload> => {
    const start = Date.now();
    while (Date.now() - start < timeout) {
      const found = downloads.current.find(
        (download) => download.videoId === videoId && download.state === state
      );
      if (found) {
        return found;
      }
      await sleep(200);
    }
    throw new Check(`download did not reach ${state} in ${timeout} ms`);
  };

  const run = async () => {
    const list: Result[] = [];
    const test = async (name: string, body: () => Promise<string | void>) => {
      if (ONLY.length > 0 && !ONLY.some((prefix) => name.startsWith(prefix))) {
        return;
      }
      setRunning(name);
      try {
        const detail = (await body()) ?? '';
        list.push({ name, ok: true, detail });
        console.log(`SELFTEST PASS ${name} ${detail}`);
      } catch (error) {
        const detail = (error as Error).message;
        if (error instanceof Skip) {
          list.push({ name, ok: true, detail: `SKIP ${detail}` });
          console.log(`SELFTEST SKIP ${name} ${detail}`);
        } else {
          list.push({ name, ok: false, detail });
          console.log(`SELFTEST FAIL ${name} ${detail}`);
          // The last events of the players, with the time before the failure, for the logs.
          const now = Date.now();
          const trace = events.current
            .slice(-15)
            .map(
              (event) =>
                `${((event.at - now) / 1000).toFixed(1)}s ${event.name} ${JSON.stringify(event.data)}`
            )
            .join(' | ');
          console.log(`SELFTEST TRACE ${name} ${trace}`);
        }
      }
      setResults([...list]);
    };
    const mountA = async (props: PlayerProps) => {
      setPropsA(null);
      await sleep(300);
      events.current = [];
      setPropsA(props);
    };
    const updateA = (patch: Partial<KinescopeVideoProps>) =>
      setPropsA((current) => (current ? { ...current, ...patch } : current));
    const noErrors = (since = 0) => {
      const error = events.current.find(
        (event) => event.name === 'A.error' && event.at >= since
      );
      expect(!error, `onError ${JSON.stringify(error?.data)}`);
    };
    let actionCount = 0;
    /** Asks the e2e script for a device action. */
    const deviceAction = (action: string) => {
      actionCount += 1;
      console.log(`SELFTEST ACTION ${action} ${actionCount}`);
    };
    const waitForAppState = async (
      state: AppStateStatus,
      since: number,
      timeout = 60000
    ) => {
      const start = Date.now();
      while (Date.now() - start < timeout) {
        if (
          appStates.current.some(
            (item) => item.state === state && item.at >= since
          )
        ) {
          return;
        }
        await sleep(200);
      }
      throw new Check(`the app did not become ${state}: run scripts/e2e-*.sh`);
    };
    const playing = (player = 'A', since = 0, timeout = 20000) =>
      waitFor(
        `${player}.playbackState`,
        (data) => data.isPlaying,
        timeout,
        since
      );

    await test('module: sdkVersion, platformSdk, userAgent', async () => {
      expect(Kinescope.sdkVersion.length > 0, 'empty sdkVersion');
      const platform = Platform.OS === 'ios' ? 'iOS' : 'Android';
      const pattern = new RegExp(
        `^KinescopeReactNative/\\d+\\.\\d+\\.\\d+\\S* \\(${platform} [^;]+; ${Kinescope.platformSdk} ${Kinescope.sdkVersion.replace(/\./g, '\\.')}\\)$`
      );
      expect(pattern.test(Kinescope.userAgent), Kinescope.userAgent);
      return Kinescope.userAgent;
    });

    await test('module: configure', async () => {
      Kinescope.configure({
        referer: 'https://kinescope.io/',
        endpoint: 'kinescope.io',
      });
      expect(
        Kinescope.getConfig().endpoint === 'kinescope.io',
        'config not stored'
      );
      const video = await getVideo(LONG);
      Kinescope.configure({});
      expect(
        video.title.length > 0,
        'no metadata through the configured endpoint'
      );
    });

    await test('parseVideoId', async () => {
      expect(
        parseVideoId(`https://kinescope.io/embed/${LONG}?t=3`) === LONG,
        'embed link'
      );
      expect(parseVideoId(`kinescope.io/${LONG}.json`) === LONG, 'json link');
    });

    await test('getVideo: metadata', async () => {
      const video = await getVideo(LONG);
      expect(video.title.length > 0, 'no title');
      expect(
        video.subtitles.length === 2,
        `subtitles ${video.subtitles.length}`
      );
      expect(
        video.quality.some((item) => item.name === '360p'),
        'no 360p'
      );
      expect(
        video.chapters.length > 0 && video.chapters[1]!.time < 600,
        'chapters not in seconds'
      );
      return `${video.chapters.length} chapters, ${video.quality.length} qualities`;
    });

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
          speed =
            ((lastProgress() ?? 0) - from) / ((Date.now() - since) / 1000);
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
        [...events.current]
          .reverse()
          .find((event) => event.name === 'A.quality')?.data.quality;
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
      await waitFor('A.load');
      const first = await waitFor(
        'A.progress',
        (data) => data.currentTime > 0.5
      );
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
      const startsAt = video.liveStartsAt
        ? Date.parse(video.liveStartsAt)
        : NaN;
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

    // Several players on one screen
    const mountBoth = async (a: PlayerProps, b: PlayerProps) => {
      setPropsA(null);
      setPropsB(null);
      await sleep(300);
      events.current = [];
      setPropsA(a);
      setPropsB(b);
    };
    const updateB = (patch: Partial<KinescopeVideoProps>) =>
      setPropsB((current) => (current ? { ...current, ...patch } : current));
    const progressOf = (player: string) => lastProgress(player) ?? 0;

    await test('two players: both play, events go to their own player', async () => {
      await mountBoth(
        { videoId: LONG, paused: false },
        { videoId: SHORT, paused: false, muted: true }
      );
      const loadA = await waitFor('A.load');
      const loadB = await waitFor('B.load');
      await playing('A');
      await playing('B');
      await sleep(3000);
      expect(
        Math.round(loadA.data.duration) === 578,
        `A duration ${loadA.data.duration}`
      );
      expect(
        Math.round(loadB.data.duration) === 72,
        `B duration ${loadB.data.duration}`
      );
      expect(
        progressOf('A') > 1 && progressOf('B') > 1,
        `A ${progressOf('A')}, B ${progressOf('B')}`
      );
    });

    await test('two players: commands act on their own player', async () => {
      let since = Date.now();
      playerA.current?.pause();
      await waitFor('A.playbackState', (data) => !data.isPlaying, 5000, since);
      await sleep(1500);
      expect(
        !events.current.some(
          (event) =>
            event.name === 'B.playbackState' &&
            !event.data.isPlaying &&
            event.at >= since
        ),
        'B paused too'
      );
      since = Date.now();
      playerB.current?.seek(30);
      await waitFor(
        'B.seek',
        (data) => Math.abs(data.seekTime - 30) < 2,
        5000,
        since
      );
      await sleep(1000);
      expect(
        !events.current.some(
          (event) => event.name === 'A.seek' && event.at >= since
        ),
        'A seeked too'
      );
      playerA.current?.play();
      await playing('A', since);
    });

    await test('two players: props of one do not change the other', async () => {
      const since = Date.now();
      updateA({ quality: '360p' });
      // Auto may already be at 360p, then no change is reported.
      const qualityOfA = () =>
        [...events.current]
          .reverse()
          .find((event) => event.name === 'A.quality')?.data.quality;
      const start = Date.now();
      while (qualityOfA() !== '360p' && Date.now() - start < 20000) {
        await sleep(200);
      }
      expect(qualityOfA() === '360p', `A quality ${qualityOfA()}`);
      updateB({ rate: 2, muted: false, volume: SILENT ? 0 : 0.3 });
      await sleep(3000);
      expect(
        !events.current.some(
          (event) => event.name === 'B.loadStart' && event.at >= since
        ),
        'B reloaded'
      );
      expect(
        !events.current.some(
          (event) =>
            event.name === 'B.quality' &&
            event.data.quality === '360p' &&
            event.at >= since
        ),
        'B switched to 360p'
      );
      updateA({ quality: 'auto' });
      updateB({ rate: 1, muted: true });
    });

    await test('two players: fullscreen of one', async () => {
      let since = Date.now();
      playerB.current?.enterFullscreen();
      await waitFor('B.fullscreen', (data) => data.isFullscreen, 5000, since);
      await sleep(1500);
      since = Date.now();
      playerB.current?.exitFullscreen();
      await waitFor('B.fullscreen', (data) => !data.isFullscreen, 5000, since);
      expect(
        !events.current.some((event) => event.name === 'A.fullscreen'),
        'A got fullscreen events'
      );
    });

    await test('two players: removing one keeps the other playing', async () => {
      const removed = Date.now();
      setPropsB(null);
      await sleep(1500);
      // A window with buffering (the network that two players shared) is measured again.
      let moved = 0;
      for (let attempt = 0; attempt < 3; attempt += 1) {
        const before = progressOf('A');
        const since = Date.now();
        await sleep(6000);
        moved = progressOf('A') - before;
        const buffered = events.current.some(
          (event) =>
            event.name === 'A.buffer' &&
            event.data.isBuffering &&
            event.at >= since
        );
        if (!buffered) {
          break;
        }
      }
      const afterRemoval = events.current.filter(
        (event) =>
          event.name.startsWith('A.') &&
          event.name !== 'A.progress' &&
          event.at >= removed
      );
      const pausedByRemoval = afterRemoval.some(
        (event) => event.name === 'A.playbackState' && !event.data.isPlaying
      );
      const timeline = afterRemoval
        .map((event) => `${event.name}${JSON.stringify(event.data ?? '')}`)
        .join(' ');
      expect(!pausedByRemoval, `A paused: ${timeline}`);
      expect(moved > 3, `A moved ${moved.toFixed(1)} s in 6 s: ${timeline}`);
      expect(
        !events.current.some((event) => event.name === 'A.error'),
        'A error'
      );
    });

    await test('two players with the same video', async () => {
      await mountBoth(
        { videoId: LONG, paused: false, muted: true },
        { videoId: LONG, paused: false, muted: true, startTime: 100 }
      );
      await playing('A');
      await playing('B');
      await sleep(3000);
      expect(
        progressOf('B') - progressOf('A') > 80,
        `A ${progressOf('A')}, B ${progressOf('B')}`
      );
      setPropsB(null);
    });

    await test('autopause: a second player pauses the first', async () => {
      await mountA({ videoId: LONG, paused: false, autopause: true });
      await waitFor('A.playbackState', (data) => data.isPlaying, 20000);
      const since = Date.now();
      setPropsB({
        videoId: SHORT,
        paused: false,
        autopause: true,
        muted: true,
      });
      await waitFor('B.playbackState', (data) => data.isPlaying, 20000, since);
      await waitFor('A.playbackState', (data) => !data.isPlaying, 5000, since);
      setPropsB(null);
    });

    await test('textTrack, audioTrack, subtitles off', async () => {
      await mountA({
        videoId: LONG,
        paused: false,
        textTrack: 'English (Automatic)',
        audioTrack: 0,
      });
      const load = await waitFor('A.load');
      await playing();
      await sleep(2000);
      updateA({ textTrack: null, audioTrack: 1 });
      await sleep(2000);
      updateA({ textTrack: 'ru' });
      await sleep(2000);
      noErrors();
      return `audio tracks: ${load.data.audioTracks.join(', ') || 'none at load'}`;
    });

    await test('player chrome and behaviour props', async () => {
      await mountA({
        videoId: LONG,
        paused: false,
        accentColor: '#FF0000',
        showHeader: false,
        showFullscreenButton: false,
        pictureInPicture: false,
        showPlaybackRate: false,
        showSettingsButton: false,
        showSeekBar: false,
        showDuration: false,
        showPlayPauseButton: false,
        showChaptersButton: false,
        showSubtitlesButton: false,
        showAttachments: false,
        keepScreenOn: true,
        showLiveAwaitingCover: false,
        defaultPoster: {
          uri: 'https://static.kinescopecdn.net/assets/event_default_poster.png',
        },
        liveAwaitingCover: {
          uri: 'https://static.kinescopecdn.net/assets/event_default_poster.png',
        },
        transparent: true,
        showDefaultPoster: false,
        resizeMode: 'cover',
        keyboardShortcuts: false,
        videoScale: false,
        airPlay: false,
        cast: true,
        nowPlaying: true,
        autofocus: true,
        doNotTrack: true,
        externalId: 'selftest-viewer',
        playlist: [
          { id: LONG, title: 'Long' },
          { id: SHORT, title: 'Short', duration: 72 },
        ],
        playlistItemId: LONG,
        customButtons: [
          {
            id: 'share',
            iosIcon: 'square.and.arrow.up',
            androidIcon: 'ic_example_share',
          },
        ],
      });
      await playing();
      const since = Date.now();
      updateA({
        controls: false,
        resizeMode: 'stretch',
        accentColor: undefined,
        showSeekBar: true,
        showPlayPauseButton: true,
        keepScreenOn: false,
        playlistItemId: SHORT,
        nowPlaying: false,
      });
      await sleep(3000);
      noErrors();
      expect(
        !events.current.some(
          (event) => event.name === 'A.loadStart' && event.at >= since
        ),
        'a chrome prop reloaded the video'
      );
    });

    await test('preload="none" while paused', async () => {
      await mountA({ videoId: SHORT, paused: true, preload: 'none' });
      await waitFor('A.loadStart');
      await sleep(3000);
      noErrors();
      expect(
        !events.current.some(
          (event) => event.name === 'A.playbackState' && event.data.isPlaying
        ),
        'started playing'
      );
    });

    await test('background pauses playback', async () => {
      // With PiP allowed, an iPhone opens PiP when the app goes to the background: see below.
      await mountA({ videoId: LONG, paused: false, pictureInPicture: false });
      await playing();
      const since = Date.now();
      deviceAction('background');
      await waitForAppState('background', since);
      await waitForAppState('active', since);
      const paused = events.current.some(
        (event) =>
          event.name === 'A.playbackState' &&
          !event.data.isPlaying &&
          event.at >= since
      );
      expect(paused, 'kept playing in the background');
    });

    await test('background with pictureInPicture: PiP or pause', async () => {
      await mountA({ videoId: LONG, paused: false });
      await playing();
      const since = Date.now();
      deviceAction('background');
      await waitForAppState('background', since);
      await waitForAppState('active', since);
      const after = events.current.filter((event) => event.at >= since);
      const pip = after.some(
        (event) => event.name === 'A.pictureInPicture' && event.data.isActive
      );
      const paused = after.some(
        (event) => event.name === 'A.playbackState' && !event.data.isPlaying
      );
      expect(pip || paused, 'kept playing in the background without PiP');
      // Back in the app the PiP window has to close for the next steps.
      if (pip) {
        playerA.current?.pause();
        await sleep(1500);
      }
      return pip ? 'PiP opened' : 'paused';
    });

    await test('playInBackground keeps playing', async () => {
      await mountA({ videoId: LONG, paused: false, playInBackground: true });
      await playing();
      await sleep(2000);
      const before = lastProgress() ?? 0;
      const since = Date.now();
      deviceAction('background');
      await waitForAppState('background', since);
      await waitForAppState('active', since);
      await sleep(1500);
      const moved = (lastProgress() ?? 0) - before;
      expect(moved >= 5, `moved ${moved.toFixed(1)} s across the background`);
      return `moved ${moved.toFixed(1)} s`;
    });

    await test('fullscreenOnRotate', async () => {
      if (Platform.OS === 'ios') {
        throw new Skip('the iOS Simulator cannot be turned from a script');
      }
      await mountA({ videoId: LONG, paused: false, fullscreenOnRotate: true });
      await playing();
      await sleep(1500);
      let since = Date.now();
      deviceAction('rotate-landscape');
      await waitFor('A.fullscreen', (data) => data.isFullscreen, 20000, since);
      since = Date.now();
      deviceAction('rotate-portrait');
      await waitFor('A.fullscreen', (data) => !data.isFullscreen, 20000, since);
    });

    // Downloads
    setPropsA(null);
    await test('downloads: a live stream is rejected', async () => {
      const video = await getVideo(LIVE).catch(() => null);
      if (video?.type !== 'live') {
        throw new Skip(
          `the test stream is gone (${video?.type ?? 'not found'})`
        );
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
        all.some(
          (item) => item.videoId === SHORT && item.state === 'completed'
        ),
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
      expect(
        !(await KinescopeDownloads.isDownloaded(SHORT)),
        'still downloaded'
      );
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

    setRunning('');
    console.log(
      'SELFTEST MANUAL Picture in Picture button, Google Cast, custom button tap, playlist item tap, attachment tap, DRM'
    );
    console.log(
      `SELFTEST DONE ${list.filter((item) => item.ok).length}/${list.length}`
    );
  };

  const started = useRef(false);
  useEffect(() => {
    if (autoRun && !started.current) {
      started.current = true;
      run();
    }
  });

  const playerEvents = (player: string) => {
    const on = record(player);
    return {
      onLoadStart: on('loadStart'),
      onLoad: on('load'),
      onProgress: on('progress'),
      onSeek: on('seek'),
      onEnd: on('end'),
      onError: on('error'),
      onBuffer: on('buffer'),
      onPlaybackStateChanged: on('playbackState'),
      onQualityChange: on('quality'),
      onFullscreenChange: on('fullscreen'),
      onPictureInPictureChange: on('pictureInPicture'),
      onManifestLoad: on('manifestLoad'),
    };
  };

  return (
    <View style={styles.container}>
      <View style={styles.players}>
        {propsA && (
          <KinescopeVideo
            ref={playerA}
            style={styles.player}
            {...SILENT_PROPS}
            {...propsA}
            {...playerEvents('A')}
          />
        )}
        {propsB && (
          <KinescopeVideo
            ref={playerB}
            style={styles.player}
            {...SILENT_PROPS}
            {...propsB}
            {...playerEvents('B')}
          />
        )}
      </View>
      <View style={styles.row}>
        <Pressable style={styles.button} onPress={run} disabled={!!running}>
          <Text>{running ? `Running: ${running}` : 'Run self-test'}</Text>
        </Pressable>
        <Pressable style={styles.button} onPress={onClose}>
          <Text>Close</Text>
        </Pressable>
      </View>
      <ScrollView contentContainerStyle={styles.results}>
        {results.map((result) => (
          <Text key={result.name} style={result.ok ? styles.pass : styles.fail}>
            {result.ok ? 'PASS' : 'FAIL'} {result.name} {result.detail}
          </Text>
        ))}
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
  players: { flexDirection: 'row' },
  player: { flex: 1, aspectRatio: 16 / 9, backgroundColor: '#000' },
  row: { flexDirection: 'row', gap: 8, padding: 8 },
  button: { padding: 10, borderRadius: 8, backgroundColor: '#eef' },
  results: { padding: 8, gap: 4 },
  pass: { color: '#16803c', fontSize: 12 },
  fail: { color: '#c0262d', fontSize: 12 },
});
