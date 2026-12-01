import { TurboModuleRegistry } from 'react-native';
import type { Spec } from './NativeKinescopeModule';

/**
 * `User-Agent` the native module builds for every Kinescope request. `undefined` where the
 * module is not available (tests, web).
 */
export function kinescopeUserAgent(): string | undefined {
  return TurboModuleRegistry.get<Spec>('KinescopeModule')?.getConstants()
    .userAgent;
}
