import { useCallback, useEffect, useRef, useState } from 'react';
import {
  Linking,
  Platform,
  Pressable,
  SafeAreaView,
  ScrollView,
  Settings,
  StatusBar,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import KinescopeVideo, {
  KinescopeDownloads,
  type KinescopeDownload,
  type KinescopeVideoRef,
  type ManifestEventLoadTypes,
  type OnLoadData,
  type QualityTypes,
} from '@kinescope/react-native-kinescope-video';
import SelfTest from './SelfTest';

// Demo videos of the Kinescope SDKs.
const VIDEOS = [
  { title: 'Subtitles', id: '4CCHqgs4MkL33akyL7jJtS' },
  { title: 'Chapters', id: 'mMLazQrkPgThuhB7kkzQ69' },
  { title: 'DRM', id: 'eNWM8F6wbVTVa8fBeR66y6' },
  // A live stream cannot be downloaded: it is left out of Downloads.
  {
    title: 'Live',
    id: 'https://kinescope.io/0cCWjgHFErjugfpv4RTYi3',
    live: true,
  },
];

function useDownloads() {
  const [downloads, setDownloads] = useState<Record<string, KinescopeDownload>>(
    {}
  );
  const refresh = useCallback(async () => {
    const list = await KinescopeDownloads.getAll();
    setDownloads(Object.fromEntries(list.map((item) => [item.videoId, item])));
  }, []);
  useEffect(() => {
    refresh();
    const subscription = KinescopeDownloads.addListener((download) =>
      setDownloads((current) => {
        const next = { ...current };
        if (download.state === 'removed') {
          delete next[download.videoId];
        } else {
          next[download.videoId] = download;
        }
        return next;
      })
    );
    return () => subscription.remove();
  }, [refresh]);
  return downloads;
}

function Button({
  title,
  onPress,
  active,
}: {
  title: string;
  onPress: () => void;
  active?: boolean;
}) {
  return (
    <Pressable
      onPress={onPress}
      style={[styles.button, active && styles.buttonActive]}
    >
      <Text style={[styles.buttonText, active && styles.buttonTextActive]}>
        {title}
      </Text>
    </Pressable>
  );
}

export default function App() {
  const player = useRef<KinescopeVideoRef>(null);
  const [videoId, setVideoId] = useState(VIDEOS[0]!.id);
  const [offline, setOffline] = useState(false);
  const [selfTest, setSelfTest] = useState(false);
  const [autoRun, setAutoRun] = useState(false);

  // `kinescopeexample://selftest` (Android) or the `-kinescopeSelfTest 1` launch argument (iOS,
  // no confirmation dialog) opens the self-test and runs it: scripts/e2e-*.sh use them.
  useEffect(() => {
    if (Platform.OS === 'ios' && Settings.get('kinescopeSelfTest')) {
      setAutoRun(true);
      setSelfTest(true);
    }
    const open = (url?: string | null) => {
      if (url?.includes('selftest')) {
        setAutoRun(true);
        setSelfTest(true);
      }
    };
    Linking.getInitialURL().then(open);
    const subscription = Linking.addEventListener('url', ({ url }) =>
      open(url)
    );
    return () => subscription.remove();
  }, []);
  const downloads = useDownloads();
  const [playing, setPlaying] = useState(false);
  // What the viewer asked for: a selected video starts when the previous one was playing.
  const [paused, setPaused] = useState(true);
  const [muted, setMuted] = useState(false);
  const [controls, setControls] = useState(true);
  const [quality, setQuality] = useState<QualityTypes>('auto');
  const [textTrack, setTextTrack] = useState<string | null | undefined>();
  const [loaded, setLoaded] = useState<OnLoadData | null>(null);
  const [manifest, setManifest] = useState<ManifestEventLoadTypes | null>(null);
  const [time, setTime] = useState(0);
  const [log, setLog] = useState<string[]>([]);

  const addLog = (line: string) =>
    setLog((lines) => [line, ...lines].slice(0, 30));

  const download = async (id: string) => {
    try {
      const qualities = await KinescopeDownloads.getQualities(id);
      // The lowest quality keeps the demo download small.
      const lowest = qualities[qualities.length - 1];
      addLog(`qualities: ${qualities.map((item) => item.name).join(', ')}`);
      await KinescopeDownloads.start(id, { height: lowest?.height });
    } catch (error) {
      addLog(`download error: ${(error as Error).message}`);
    }
  };

  const selectVideo = (id: string, playOffline = false) => {
    setOffline(playOffline);
    setVideoId(id);
    setLoaded(null);
    setManifest(null);
    setQuality('auto');
    setTextTrack(undefined);
    setTime(0);
  };

  if (selfTest) {
    return (
      <SafeAreaView style={styles.container}>
        <SelfTest autoRun={autoRun} onClose={() => setSelfTest(false)} />
      </SafeAreaView>
    );
  }

  return (
    <SafeAreaView style={styles.container}>
      <KinescopeVideo
        ref={player}
        style={styles.player}
        videoId={videoId}
        offline={offline}
        paused={paused}
        playlist={VIDEOS.map((video) => ({ id: video.id, title: video.title }))}
        playlistItemId={videoId}
        onPlaylistItemSelect={({ id }) => selectVideo(id)}
        customButtons={[
          {
            id: 'share',
            iosIcon: 'square.and.arrow.up',
            androidIcon: 'ic_example_share',
          },
        ]}
        onCustomButtonPress={({ id }) => addLog(`custom button: ${id}`)}
        onPictureInPictureChange={({ isActive }) => addLog(`pip: ${isActive}`)}
        muted={muted}
        controls={controls}
        quality={quality}
        textTrack={textTrack}
        accentColor="#6161FC"
        onManifestLoad={setManifest}
        onManifestError={(error) => addLog(`manifest error: ${error}`)}
        onLoadStart={() => addLog('loadStart')}
        onLoad={(data) => {
          setLoaded(data);
          addLog(`load: ${Math.round(data.duration)}s`);
        }}
        onProgress={({ currentTime }) => setTime(currentTime)}
        onSeek={({ seekTime }) => addLog(`seek: ${seekTime.toFixed(1)}`)}
        onBuffer={({ isBuffering }) => addLog(`buffer: ${isBuffering}`)}
        onPlaybackStateChanged={({ isPlaying }) => {
          setPlaying(isPlaying);
          if (isPlaying) {
            setPaused(false);
          }
          addLog(`playing: ${isPlaying}`);
        }}
        onQualityChange={({ quality: name }) => addLog(`quality: ${name}`)}
        onFullscreenChange={({ isFullscreen }) =>
          addLog(`fullscreen: ${isFullscreen}`)
        }
        onEnd={() => addLog('end')}
        onError={({ error }) => addLog(`error ${error.code}: ${error.message}`)}
      />

      <ScrollView contentContainerStyle={styles.content}>
        <Text style={styles.title}>{manifest?.title ?? '…'}</Text>
        <Text style={styles.caption}>
          {time.toFixed(1)} / {Math.round(loaded?.duration ?? 0)} s
        </Text>

        <Button title="Self-test" onPress={() => setSelfTest(true)} />

        <Text style={styles.section}>Video</Text>
        <View style={styles.row}>
          {VIDEOS.map((video) => (
            <Button
              key={video.id}
              title={video.title}
              active={video.id === videoId}
              onPress={() => selectVideo(video.id)}
            />
          ))}
        </View>

        <Text style={styles.section}>Playback</Text>
        <View style={styles.row}>
          <Button
            title={playing ? 'Pause' : 'Play'}
            onPress={() => {
              setPaused(playing);
              if (playing) {
                player.current?.pause();
              } else {
                player.current?.play();
              }
            }}
          />
          <Button
            title="-10s"
            onPress={() => player.current?.seek(Math.max(0, time - 10))}
          />
          <Button
            title="+10s"
            onPress={() => player.current?.seek(time + 10)}
          />
          <Button
            title={muted ? 'Unmute' : 'Mute'}
            onPress={() => setMuted((value) => !value)}
          />
          <Button
            title="Fullscreen"
            onPress={() => player.current?.enterFullscreen()}
          />
          <Button
            title={controls ? 'Hide controls' : 'Show controls'}
            onPress={() => setControls((value) => !value)}
          />
        </View>

        {loaded && loaded.qualities.length > 0 && (
          <>
            <Text style={styles.section}>Quality</Text>
            <View style={styles.row}>
              {loaded.qualities.map((name) => (
                <Button
                  key={name}
                  title={name}
                  active={name === quality}
                  onPress={() => setQuality(name as QualityTypes)}
                />
              ))}
            </View>
          </>
        )}

        {loaded && loaded.subtitles.length > 0 && (
          <>
            <Text style={styles.section}>Subtitles</Text>
            <View style={styles.row}>
              <Button
                title="Off"
                active={textTrack === null}
                onPress={() => setTextTrack(null)}
              />
              {loaded.subtitles.map((name) => (
                <Button
                  key={name}
                  title={name}
                  active={name === textTrack}
                  onPress={() => setTextTrack(name)}
                />
              ))}
            </View>
          </>
        )}

        {manifest && manifest.chapters.length > 0 && (
          <>
            <Text style={styles.section}>Chapters</Text>
            <View style={styles.row}>
              {manifest.chapters.map((chapter) => (
                <Button
                  key={`${chapter.time}-${chapter.title}`}
                  title={chapter.title}
                  onPress={() => player.current?.seek(chapter.time)}
                />
              ))}
            </View>
          </>
        )}

        <Text style={styles.section}>Downloads</Text>
        {VIDEOS.filter((video) => !video.live).map((video) => {
          const item = downloads[video.id];
          return (
            <View key={video.id} style={styles.download}>
              <Text>
                {video.title}:{' '}
                {item
                  ? `${item.state} ${Math.round(item.progress * 100)}%${item.error ? ` ${item.error}` : ''}`
                  : 'not downloaded'}
              </Text>
              <View style={styles.row}>
                {!item && (
                  <Button title="Download" onPress={() => download(video.id)} />
                )}
                {item?.state === 'downloading' && (
                  <Button
                    title="Pause"
                    onPress={() => KinescopeDownloads.pause(video.id)}
                  />
                )}
                {item?.state === 'paused' && (
                  <Button
                    title="Resume"
                    onPress={() => KinescopeDownloads.resume(video.id)}
                  />
                )}
                {item?.state === 'completed' && (
                  <Button
                    title="Play offline"
                    active={offline && videoId === video.id}
                    onPress={() => selectVideo(video.id, true)}
                  />
                )}
                {item && (
                  <Button
                    title="Delete"
                    onPress={() => KinescopeDownloads.remove(video.id)}
                  />
                )}
              </View>
            </View>
          );
        })}

        <Text style={styles.section}>Events</Text>
        {log.map((line, index) => (
          <Text key={`${index}-${line}`} style={styles.log}>
            {line}
          </Text>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    backgroundColor: '#fff',
    paddingTop: Platform.OS === 'android' ? StatusBar.currentHeight : 0,
  },
  download: {
    gap: 6,
  },
  player: {
    width: '100%',
    aspectRatio: 16 / 9,
    backgroundColor: '#000',
  },
  content: {
    padding: 16,
    gap: 8,
  },
  title: {
    fontSize: 18,
    fontWeight: '600',
  },
  caption: {
    color: '#666',
  },
  section: {
    marginTop: 8,
    fontWeight: '600',
  },
  row: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 8,
  },
  button: {
    paddingHorizontal: 12,
    paddingVertical: 8,
    borderRadius: 8,
    backgroundColor: '#eef',
  },
  buttonActive: {
    backgroundColor: '#6161FC',
  },
  buttonText: {
    color: '#333',
  },
  buttonTextActive: {
    color: '#fff',
  },
  log: {
    fontFamily: 'Menlo',
    fontSize: 12,
    color: '#444',
  },
});
