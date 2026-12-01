import { beforeEach, describe, expect, it, jest } from '@jest/globals';

jest.mock('../NativeKinescopeModule', () => ({
  __esModule: true,
  default: {
    getConstants: jest.fn(() => ({
      sdkVersion: '1.2.3',
      platformSdk: 'test-sdk',
      userAgent: 'KinescopeReactNative/2.0.0 (iOS 26.6; test-sdk 1.2.3)',
    })),
    configure: jest.fn(),
    setLoggingEnabled: jest.fn(),
    setAnalyticsEnabled: jest.fn(),
    onAnalyticsEvent: jest.fn(() => ({ remove: jest.fn() })),
  },
}));

const native = jest.requireMock('../NativeKinescopeModule') as {
  default: Record<string, jest.Mock>;
};
const { Kinescope } = require('../Kinescope') as typeof import('../Kinescope');

beforeEach(() => {
  jest.clearAllMocks();
});

describe('Kinescope', () => {
  it('reads the SDK constants', () => {
    expect(Kinescope.sdkVersion).toBe('1.2.3');
    expect(Kinescope.platformSdk).toBe('test-sdk');
    expect(Kinescope.userAgent).toBe(
      'KinescopeReactNative/2.0.0 (iOS 26.6; test-sdk 1.2.3)'
    );
  });

  it('configure sends empty strings for missing values and keeps the config', () => {
    Kinescope.configure({ endpoint: 'https://e/' });
    expect(native.default.configure).toHaveBeenCalledWith({
      referer: '',
      endpoint: 'https://e/',
    });
    expect(Kinescope.getConfig()).toEqual({ endpoint: 'https://e/' });
  });

  it('configure replaces the previous config', () => {
    Kinescope.configure({ referer: 'https://a/', endpoint: 'https://e/' });
    Kinescope.configure({ referer: 'https://b/' });
    expect(Kinescope.getConfig()).toEqual({ referer: 'https://b/' });
  });

  it('getConfig returns a copy', () => {
    Kinescope.configure({ referer: 'https://a/' });
    const config = Kinescope.getConfig();
    config.referer = 'changed';
    expect(Kinescope.getConfig().referer).toBe('https://a/');
  });

  it('setLoggingEnabled', () => {
    Kinescope.setLoggingEnabled(true);
    expect(native.default.setLoggingEnabled).toHaveBeenCalledWith(true);
  });

  it('addAnalyticsListener turns analytics on and subscribes', () => {
    const listener = jest.fn();
    const subscription = Kinescope.addAnalyticsListener(listener);
    expect(native.default.setAnalyticsEnabled).toHaveBeenCalledWith(true);
    expect(native.default.onAnalyticsEvent).toHaveBeenCalledWith(listener);
    expect(subscription).toHaveProperty('remove');
  });
});
