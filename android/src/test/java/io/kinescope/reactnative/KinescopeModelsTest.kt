package io.kinescope.reactnative

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class KinescopeDownloadMetaTest {

  @Test
  fun roundTripThroughTheDownloadRequest() {
    val meta = KinescopeDownloadMeta(
      videoId = "id",
      title = "Заголовок",
      duration = 72.5,
      posterUrl = "https://poster",
      hlsLink = "https://hls",
      licenseUrl = "https://license?token=t",
      qualities = emptyList(),
      height = 480,
      qualityName = "480p",
    )
    val restored = KinescopeDownloadMeta.fromRequestData(meta.toJson().toByteArray(StandardCharsets.UTF_8))
    assertEquals(meta, restored)
  }

  @Test
  fun emptyValuesComeBackAsNull() {
    val meta = KinescopeDownloadMeta("id", "", 0.0, "", "https://hls", null, emptyList())
    val restored = KinescopeDownloadMeta.fromRequestData(meta.toJson().toByteArray())!!
    assertNull(restored.licenseUrl)
    assertNull(restored.qualityName)
    assertEquals(0, restored.height)
  }

  @Test
  fun badDataIsNull() {
    assertNull(KinescopeDownloadMeta.fromRequestData(null))
    assertNull(KinescopeDownloadMeta.fromRequestData(ByteArray(0)))
    assertNull(KinescopeDownloadMeta.fromRequestData("not json".toByteArray()))
  }
}

class KinescopeGlobalConfigTest {

  @After
  fun reset() {
    KinescopeGlobalConfig.configure("", "")
  }

  @Test
  fun defaults() {
    KinescopeGlobalConfig.configure("", "")
    assertEquals("https://kinescope.io/", KinescopeGlobalConfig.effectiveEndpoint)
    assertEquals("https://kinescope.io/", KinescopeGlobalConfig.effectiveReferer(null))
  }

  @Test
  fun configuredValues() {
    KinescopeGlobalConfig.configure(" https://site/ ", "video.example.com")
    assertEquals("https://video.example.com/", KinescopeGlobalConfig.effectiveEndpoint)
    assertEquals("https://site/", KinescopeGlobalConfig.effectiveReferer(null))
    assertEquals("https://site/", KinescopeGlobalConfig.effectiveReferer("  "))
    assertEquals("https://player/", KinescopeGlobalConfig.effectiveReferer("https://player/"))
  }

  @Test
  fun userAgentNamesTheBridgeVersionAndPlatform() {
    val userAgent = KinescopeGlobalConfig.userAgent
    assertTrue(userAgent, userAgent.startsWith("KinescopeReactNative/${BuildConfig.PACKAGE_VERSION} (Android "))
    assertTrue(userAgent, userAgent.endsWith("; kotlin-kinescope-player ${BuildConfig.KINESCOPE_SDK_VERSION})"))
  }
}

class KinescopeVideoEventTest {

  @Test
  fun registrationNames() {
    assertEquals("onLoadStart", KinescopeVideoEvent.registrationName("topLoadStart"))
    assertEquals("onPictureInPictureChange", KinescopeVideoEvent.registrationName("topPictureInPictureChange"))
  }

  @Test
  fun everyEventOfTheSpecIsRegistered() {
    val expected = setOf(
      "onLoadStart", "onLoad", "onProgress", "onSeek", "onEnd", "onError", "onBuffer",
      "onPlaybackStateChanged", "onQualityChange", "onFullscreenChange", "onPlaylistItemSelect",
      "onCustomButtonPress", "onAttachmentPress", "onPictureInPictureChange",
    )
    assertEquals(expected, KinescopeVideoEvent.ALL.map(KinescopeVideoEvent::registrationName).toSet())
  }

  @Test
  fun onlyProgressCoalesces() {
    KinescopeVideoEvent.ALL.forEach { name ->
      val event = KinescopeVideoEvent(1, 2, name, com.facebook.react.bridge.JavaOnlyMap())
      assertEquals(name == KinescopeVideoEvent.EVENT_PROGRESS, event.canCoalesce())
    }
  }
}

class KinescopeVideoPropsTest {

  @Test
  fun aNewPlayerOnlyForLoadProps() {
    val props = KinescopeVideoProps(videoId = "a")
    val key = props.playerKey()
    listOf<(KinescopeVideoProps) -> Unit>(
      { it.paused = false },
      { it.muted = true },
      { it.quality = "720p" },
      { it.textTrack = "en" },
      { it.controls = false },
      { it.accentColor = 0xFF0000 },
      { it.playlist = listOf(KinescopePlaylistProp("x", "X", 0.0, "", "")) },
    ).forEach { change ->
      assertEquals(key, props.copy().also(change).playerKey())
    }
    listOf<(KinescopeVideoProps) -> Unit>(
      { it.videoId = "b" },
      { it.drmAuthToken = "t" },
      { it.referer = "https://site/" },
      { it.offline = true },
      { it.background = true },
      { it.autofocus = true },
    ).forEach { change ->
      assertNotEquals(key, props.copy().also(change).playerKey())
    }
  }

  @Test
  fun defaultsMatchTheSpec() {
    val props = KinescopeVideoProps()
    assertTrue(props.paused)
    assertEquals(1f, props.volume)
    assertEquals("auto", props.quality)
    assertEquals(-1.0, props.startTime, 0.0)
    assertEquals("metadata", props.preload)
    assertTrue(props.controls)
    assertEquals(-1, props.audioTrack)
    assertEquals(250.0, props.progressUpdateInterval, 0.0)
  }
}
