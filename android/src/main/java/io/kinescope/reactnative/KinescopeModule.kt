package io.kinescope.reactnative

import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.UiThreadUtil
import com.facebook.react.module.annotations.ReactModule
import io.kinescope.reactnative.downloads.KinescopeDownloadException
import io.kinescope.reactnative.downloads.KinescopeDownloads

/** `Kinescope` and `KinescopeDownloads` of the JS API. */
@ReactModule(name = KinescopeModule.NAME)
class KinescopeModule(reactContext: ReactApplicationContext) : NativeKinescopeModuleSpec(reactContext) {

  init {
    KinescopeModuleEvents.onDownloadChange = { emitOnDownloadChange(it) }
    KinescopeModuleEvents.onAnalyticsEvent = { emitOnAnalyticsEvent(it) }
    UiThreadUtil.runOnUiThread { KinescopeDownloads.init(reactContext) }
  }

  override fun getName(): String = NAME

  override fun getTypedExportedConstants(): MutableMap<String, Any> = mutableMapOf(
    "sdkVersion" to SDK_VERSION,
    "platformSdk" to "kotlin-kinescope-player",
    "userAgent" to KinescopeGlobalConfig.userAgent,
  )

  override fun invalidate() {
    KinescopeModuleEvents.onDownloadChange = null
    KinescopeModuleEvents.onAnalyticsEvent = null
    super.invalidate()
  }

  // region Configuration

  override fun configure(config: ReadableMap) {
    KinescopeGlobalConfig.configure(
      referer = config.getStringOrEmpty("referer"),
      endpoint = config.getStringOrEmpty("endpoint"),
    )
  }

  /** The Android SDK always writes its logs to logcat. */
  override fun setLoggingEnabled(enabled: Boolean) = Unit

  override fun setAnalyticsEnabled(enabled: Boolean) {
    KinescopeModuleEvents.analyticsEnabled = enabled
  }

  // endregion

  // region Downloads

  override fun getDownloadQualities(videoId: String, drmAuthToken: String, promise: Promise) {
    UiThreadUtil.runOnUiThread {
      KinescopeDownloads.qualities(videoId, drmAuthToken) { result ->
        result.fold(
          onSuccess = { qualities ->
            val array = Arguments.createArray()
            qualities.forEach { (name, height) ->
              array.pushMap(Arguments.createMap().apply {
                putString("name", name)
                putDouble("height", height.toDouble())
              })
            }
            promise.resolve(array)
          },
          onFailure = { promise.rejectWith(it) },
        )
      }
    }
  }

  override fun startDownload(videoId: String, options: ReadableMap, promise: Promise) {
    val height = if (options.hasKey("height")) options.getDouble("height").toInt() else 0
    val drmAuthToken = options.getStringOrEmpty("drmAuthToken")
    UiThreadUtil.runOnUiThread {
      KinescopeDownloads.start(videoId, height, drmAuthToken) { result ->
        result.fold(
          onSuccess = { promise.resolve(null) },
          onFailure = { promise.rejectWith(it) },
        )
      }
    }
  }

  // Every download call goes to the UI thread, after the initialization the constructor posted there.

  override fun pauseDownload(videoId: String, promise: Promise) = onDownloadsThread(promise) {
    KinescopeDownloads.pause(videoId)
    null
  }

  override fun resumeDownload(videoId: String, promise: Promise) = onDownloadsThread(promise) {
    KinescopeDownloads.resume(videoId)
    null
  }

  override fun removeDownload(videoId: String, promise: Promise) = onDownloadsThread(promise) {
    KinescopeDownloads.remove(videoId)
  }

  override fun removeAllDownloads(promise: Promise) = onDownloadsThread(promise) {
    KinescopeDownloads.removeAll()
    null
  }

  override fun getDownloads(promise: Promise) = onDownloadsThread(promise) {
    Arguments.createArray().apply { KinescopeDownloads.list().forEach { pushMap(it) } }
  }

  private fun onDownloadsThread(promise: Promise, block: () -> Any?) {
    UiThreadUtil.runOnUiThread {
      try {
        KinescopeDownloads.init(reactApplicationContext)
        promise.resolve(block())
      } catch (e: Exception) {
        promise.rejectWith(e)
      }
    }
  }

  // endregion

  private fun Promise.rejectWith(error: Throwable) {
    val code = (error as? KinescopeDownloadException)?.code ?: "ERROR"
    reject(code, error.message ?: code, error)
  }

  private fun ReadableMap.getStringOrEmpty(key: String): String =
    if (hasKey(key) && !isNull(key)) getString(key).orEmpty() else ""

  companion object {
    const val NAME = "KinescopeModule"
    /** Version of `io.kinescope:kotlin-kinescope-player`, kept in step with build.gradle. */
    const val SDK_VERSION = BuildConfig.KINESCOPE_SDK_VERSION
  }
}
