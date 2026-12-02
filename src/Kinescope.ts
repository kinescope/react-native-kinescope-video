import type { EventSubscription } from 'react-native';
import NativeKinescopeModule from './NativeKinescopeModule';
import { getConfig, setConfig, type KinescopeConfig } from './config';

export type { KinescopeConfig };

let analyticsListeners = 0;

export type KinescopeAnalyticsEvent = {
  /** `play`, `pause`, `seek`, `qualitychanged`, … */
  event: string;
  /** Event payload as the SDK formats it (protobuf text on iOS, `key: value;` pairs on Android). */
  data: string;
};

export const Kinescope = {
  /** Version of the native Kinescope SDK in use. */
  get sdkVersion(): string {
    return NativeKinescopeModule.getConstants().sdkVersion;
  },

  /**
   * `User-Agent` of every Kinescope request of the players, downloads and `getVideo`:
   * `KinescopeReactNative/<version> (<platform> <os version>; <native SDK> <version>)`.
   */
  get userAgent(): string {
    return NativeKinescopeModule.getConstants().userAgent;
  },

  /** `ios-kinescope-player` or `kotlin-kinescope-player`. */
  get platformSdk(): string {
    return NativeKinescopeModule.getConstants().platformSdk;
  },

  /** Sets the configuration for every player and the downloads. Call it once at launch. */
  configure(config: KinescopeConfig): void {
    setConfig(config);
    NativeKinescopeModule.configure({
      referer: config.referer ?? '',
      endpoint: config.endpoint ?? '',
    });
  },

  getConfig(): KinescopeConfig {
    return getConfig();
  },

  /**
   * SDK logs to the Xcode console / logcat. On iOS the SDK writes logs only
   * when it is built in Debug. Android SDK always logs to logcat.
   */
  setLoggingEnabled(enabled: boolean): void {
    NativeKinescopeModule.setLoggingEnabled(enabled);
  },

  /**
   * Listens to the analytics events the players send to Kinescope.
   * Players with `doNotTrack` send nothing on iOS.
   */
  addAnalyticsListener(
    listener: (event: KinescopeAnalyticsEvent) => void
  ): EventSubscription {
    analyticsListeners += 1;
    NativeKinescopeModule.setAnalyticsEnabled(true);
    const subscription = NativeKinescopeModule.onAnalyticsEvent(listener);
    let removed = false;
    return {
      remove() {
        if (removed) {
          return;
        }
        removed = true;
        subscription.remove();
        analyticsListeners -= 1;
        // The players stop sending the events once nobody listens.
        if (analyticsListeners === 0) {
          NativeKinescopeModule.setAnalyticsEnabled(false);
        }
      },
    };
  },
};
