import type { RefObject } from 'react';
import { Platform, Settings, type AppStateStatus } from 'react-native';
import type {
  KinescopeDownload,
  KinescopeVideoProps,
  KinescopeVideoRef,
} from '@kinescope/react-native-kinescope-video';

/** 578 s, two subtitle tracks, chapters, 360p…2160p. */
export const LONG = '4CCHqgs4MkL33akyL7jJtS';
/** 72 s, portrait, chapters, one quality. */
export const SHORT = 'mMLazQrkPgThuhB7kkzQ69';
/** Test live stream: skipped when it is off the air. */
export const LIVE = 'https://kinescope.io/0cCWjgHFErjugfpv4RTYi3';

export type Event = { name: string; data: any; at: number };
export type Result = { name: string; ok: boolean; detail: string };
export type PlayerProps = Partial<KinescopeVideoProps> & { videoId: string };

export const sleep = (ms: number) =>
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
export const SILENT =
  Platform.OS === 'ios' && Boolean(Settings.get('kinescopeSelfTestSilent'));
export const SILENT_PROPS: Partial<KinescopeVideoProps> = SILENT
  ? { volume: 0 }
  : {};

class Check extends Error {}
/** A step that cannot run on this platform. */
export class Skip extends Error {}
export function expect(condition: unknown, message: string): asserts condition {
  if (!condition) {
    throw new Check(message);
  }
}

/** What the self-test component gives the steps: its players and what they recorded. */
export type HarnessDeps = {
  playerA: RefObject<KinescopeVideoRef | null>;
  playerB: RefObject<KinescopeVideoRef | null>;
  events: { current: Event[] };
  analytics: { current: string[] };
  downloads: { current: KinescopeDownload[] };
  appStates: { current: { state: AppStateStatus; at: number }[] };
  setPropsA: (
    props:
      PlayerProps | null | ((current: PlayerProps | null) => PlayerProps | null)
  ) => void;
  setPropsB: (
    props:
      PlayerProps | null | ((current: PlayerProps | null) => PlayerProps | null)
  ) => void;
  setResults: (results: Result[]) => void;
  setRunning: (name: string) => void;
};

/** One run of the self-test: the steps, the results, and the helpers the steps use. */
export function createHarness(deps: HarnessDeps) {
  const { events, downloads, appStates, setPropsA, setPropsB } = deps;
  const list: Result[] = [];
  let actionCount = 0;

  const test = async (name: string, body: () => Promise<string | void>) => {
    if (ONLY.length > 0 && !ONLY.some((prefix) => name.startsWith(prefix))) {
      return;
    }
    deps.setRunning(name);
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
    deps.setResults([...list]);
  };

  /** Prints the summary line the e2e scripts wait for. */
  const finish = () => {
    deps.setRunning('');
    console.log(
      'SELFTEST MANUAL Picture in Picture button, Google Cast, custom button tap, playlist item tap, attachment tap, DRM'
    );
    console.log(
      `SELFTEST DONE ${list.filter((item) => item.ok).length}/${list.length}`
    );
  };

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

  const progressOf = (player: string) => lastProgress(player) ?? 0;

  const playing = (player = 'A', since = 0, timeout = 20000) =>
    waitFor(
      `${player}.playbackState`,
      (data) => data.isPlaying,
      timeout,
      since
    );

  const noErrors = (since = 0) => {
    const error = events.current.find(
      (event) => event.name === 'A.error' && event.at >= since
    );
    expect(!error, `onError ${JSON.stringify(error?.data)}`);
  };

  const mountA = async (props: PlayerProps) => {
    setPropsA(null);
    await sleep(300);
    events.current = [];
    setPropsA(props);
  };
  const updateA = (patch: Partial<KinescopeVideoProps>) =>
    setPropsA((current) => (current ? { ...current, ...patch } : current));

  /** Several players on one screen. */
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

  return {
    ...deps,
    test,
    finish,
    waitFor,
    lastProgress,
    progressOf,
    playing,
    noErrors,
    mountA,
    updateA,
    mountBoth,
    updateB,
    deviceAction,
    waitForAppState,
    waitForDownload,
  };
}

export type Harness = ReturnType<typeof createHarness>;
