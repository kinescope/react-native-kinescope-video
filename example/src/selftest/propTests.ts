import { LONG, SHORT, expect, sleep, type Harness } from './harness';

/** Tracks, the player chrome and the behaviour props: set and changed without errors or reloads. */
export async function propTests({
  test,
  mountA,
  updateA,
  waitFor,
  playing,
  noErrors,
  events,
}: Harness) {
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
}
