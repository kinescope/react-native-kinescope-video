import {
  TurboModuleRegistry,
  type CodegenTypes,
  type TurboModule,
} from 'react-native';

export type NativeConfig = {
  referer?: string;
  endpoint?: string;
};

export type NativeDownloadQuality = {
  name: string;
  height: CodegenTypes.Double;
};

export type NativeDownloadOptions = {
  /** Video height of the rendition, 0 lets the SDK choose. */
  height: CodegenTypes.Double;
  drmAuthToken: string;
};

export type NativeDownload = {
  videoId: string;
  /** `queued`, `downloading`, `paused`, `completed`, `failed`, `removed` */
  state: string;
  /** 0…1 */
  progress: CodegenTypes.Double;
  bytesDownloaded: CodegenTypes.Double;
  title: string;
  duration: CodegenTypes.Double;
  posterUrl: string;
  height: CodegenTypes.Double;
  error: string;
};

export type NativeAnalyticsEvent = {
  event: string;
  data: string;
};

export interface Spec extends TurboModule {
  readonly getConstants: () => {
    sdkVersion: string;
    platformSdk: string;
    /** `KinescopeReactNative/<version> (<platform> <os version>; <native SDK> <version>)` */
    userAgent: string;
  };

  configure(config: NativeConfig): void;
  setLoggingEnabled(enabled: boolean): void;
  setAnalyticsEnabled(enabled: boolean): void;

  getDownloadQualities(
    videoId: string,
    drmAuthToken: string
  ): Promise<NativeDownloadQuality[]>;
  startDownload(videoId: string, options: NativeDownloadOptions): Promise<void>;
  pauseDownload(videoId: string): Promise<void>;
  resumeDownload(videoId: string): Promise<void>;
  removeDownload(videoId: string): Promise<boolean>;
  removeAllDownloads(): Promise<void>;
  getDownloads(): Promise<NativeDownload[]>;

  readonly onDownloadChange: CodegenTypes.EventEmitter<NativeDownload>;
  readonly onAnalyticsEvent: CodegenTypes.EventEmitter<NativeAnalyticsEvent>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('KinescopeModule');
