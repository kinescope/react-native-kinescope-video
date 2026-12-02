import { Platform } from 'react-native';
import {
  Kinescope,
  getVideo,
  parseVideoId,
} from '@kinescope/react-native-kinescope-video';
import { LONG, expect, type Harness } from './harness';

/** The module and the metadata API, without a player. */
export async function moduleTests({ test }: Harness) {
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
    expect(video.subtitles.length === 2, `subtitles ${video.subtitles.length}`);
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
}
