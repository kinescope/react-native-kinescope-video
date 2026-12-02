import { Platform } from 'react-native';
import { LONG, Skip, expect, sleep, type Harness } from './harness';

/**
 * Steps that need the device: `SELFTEST ACTION` lines that `scripts/e2e-*.sh` performs
 * (background, rotation).
 */
export async function deviceTests({
  test,
  mountA,
  waitFor,
  lastProgress,
  playing,
  deviceAction,
  waitForAppState,
  events,
  playerA,
}: Harness) {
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
}
