import { useCallback, useEffect, useRef, useState } from 'react';
import {
  AppState,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  View,
  type AppStateStatus,
} from 'react-native';
import KinescopeVideo, {
  Kinescope,
  KinescopeDownloads,
  type KinescopeDownload,
  type KinescopeVideoRef,
} from '@kinescope/react-native-kinescope-video';
import {
  SILENT_PROPS,
  createHarness,
  type Event,
  type PlayerProps,
  type Result,
} from './selftest/harness';
import { moduleTests } from './selftest/moduleTests';
import { playbackTests } from './selftest/playbackTests';
import { twoPlayerTests } from './selftest/twoPlayerTests';
import { propTests } from './selftest/propTests';
import { deviceTests } from './selftest/deviceTests';
import { downloadTests } from './selftest/downloadTests';

/**
 * Runs every feature of the bridge that can be checked without a person: from JS, or with
 * `SELFTEST ACTION` steps that `scripts/e2e-*.sh` performs on the device (background, rotation).
 * The steps are in `selftest/`, in the order they run here.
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

  const run = async () => {
    const harness = createHarness({
      playerA,
      playerB,
      events,
      analytics,
      downloads,
      appStates,
      setPropsA,
      setPropsB,
      setResults,
      setRunning,
    });
    await moduleTests(harness);
    await playbackTests(harness);
    await twoPlayerTests(harness);
    await propTests(harness);
    await deviceTests(harness);
    await downloadTests(harness);
    harness.finish();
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
