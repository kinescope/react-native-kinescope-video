import { LONG, SHORT, SILENT, expect, sleep, type Harness } from './harness';

/** Several players on one screen: each keeps its own events, commands and props. */
export async function twoPlayerTests({
  test,
  mountA,
  mountBoth,
  updateA,
  updateB,
  setPropsB,
  waitFor,
  playing,
  progressOf,
  events,
  playerA,
  playerB,
}: Harness) {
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
      [...events.current].reverse().find((event) => event.name === 'A.quality')
        ?.data.quality;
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
}
