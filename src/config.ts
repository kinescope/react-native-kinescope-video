export type KinescopeConfig = {
  /**
   * `Referer` for metadata, stream and DRM requests of every player, unless
   * the player has its own `referer`. Default: `https://kinescope.io/`.
   */
  referer?: string;
  /** Host for `{videoId}.json`, e.g. a custom player domain. Default: `https://kinescope.io/`. */
  endpoint?: string;
};

let currentConfig: KinescopeConfig = {};

export function getConfig(): KinescopeConfig {
  return { ...currentConfig };
}

export function setConfig(config: KinescopeConfig): void {
  currentConfig = { ...config };
}
