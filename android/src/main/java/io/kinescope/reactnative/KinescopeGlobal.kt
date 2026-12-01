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
  val userAgent: String = KinescopeMappings.userAgent(
    BuildConfig.PACKAGE_VERSION,
    android.os.Build.VERSION.RELEASE,
    BuildConfig.KINESCOPE_SDK_VERSION,
  )

  @Volatile var referer: String? = null
  @Volatile var endpoint: String? = null

  fun configure(referer: String, endpoint: String) {
    this.referer = referer.trim().ifEmpty { null }
    this.endpoint = endpoint.trim().ifEmpty { null }?.let(KinescopeMappings::normalizeEndpoint)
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
