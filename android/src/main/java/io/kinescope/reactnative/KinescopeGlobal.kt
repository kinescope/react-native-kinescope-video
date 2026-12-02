package io.kinescope.reactnative

import com.facebook.react.bridge.WritableMap

/**
 * `Kinescope.configure` from JS. The Android SDK has no global config, so the values
 * go into the options of every player and into the downloads.
 */
internal object KinescopeGlobalConfig {
  const val DEFAULT_ENDPOINT = "https://kinescope.io/"
  const val DEFAULT_REFERER = "https://kinescope.io/"
  /** The SDK picks the DRM by `User-Agent`: it names the bridge, its version and the platform. */
  val userAgent: String = kinescopeUserAgent(
    BuildConfig.PACKAGE_VERSION,
    android.os.Build.VERSION.RELEASE,
    BuildConfig.KINESCOPE_SDK_VERSION,
  )

  @Volatile var referer: String? = null
  @Volatile var endpoint: String? = null

  fun configure(referer: String, endpoint: String) {
    this.referer = referer.trim().ifEmpty { null }
    this.endpoint = endpoint.trim().ifEmpty { null }?.let(::normalizeEndpoint)
  }

  val effectiveEndpoint: String
    get() = endpoint ?: DEFAULT_ENDPOINT

  fun effectiveReferer(override: String?): String =
    override?.trim()?.ifEmpty { null } ?: referer ?: DEFAULT_REFERER
}

/** Events of `KinescopeModule`, sent by the views and the downloads while the module exists. */
internal object KinescopeModuleEvents {
  @Volatile var analyticsEnabled = false
  @Volatile var onDownloadChange: ((WritableMap) -> Unit)? = null
  @Volatile var onAnalyticsEvent: ((WritableMap) -> Unit)? = null
}

/**
 * `User-Agent` of every Kinescope request:
 * `KinescopeReactNative/2.0.0 (Android 16; kotlin-kinescope-player 0.1.23)`.
 */
internal fun kinescopeUserAgent(packageVersion: String, osVersion: String?, sdkVersion: String): String =
  "KinescopeReactNative/$packageVersion (Android ${osVersion ?: "unknown"}; kotlin-kinescope-player $sdkVersion)"

/** `https://` and a trailing `/` for a host such as `video.example.com`. */
internal fun normalizeEndpoint(value: String): String {
  val withScheme = if (value.contains("://")) value else "https://$value"
  return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
}
