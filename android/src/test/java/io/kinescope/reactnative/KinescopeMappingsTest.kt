package io.kinescope.reactnative

import androidx.media3.exoplayer.offline.Download
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KinescopeMappingsTest {

  @Test
  fun qualityOption() {
    assertEquals("auto", KinescopeMappings.qualityOption("auto"))
    assertEquals("auto", KinescopeMappings.qualityOption(""))
    assertEquals("auto", KinescopeMappings.qualityOption(" AUTO "))
    assertEquals("audio", KinescopeMappings.qualityOption("audio"))
    assertEquals("audio", KinescopeMappings.qualityOption("audio_only"))
    assertEquals("720", KinescopeMappings.qualityOption("720p"))
    assertEquals("1080", KinescopeMappings.qualityOption("1080p60"))
    assertEquals("360", KinescopeMappings.qualityOption("360"))
    assertEquals("auto", KinescopeMappings.qualityOption("best"))
  }

  @Test
  fun qualityNameFromQualityMap() {
    val map = listOf("1080p" to 1080, "720p" to 720, "480p" to 854)
    assertEquals("720p", KinescopeMappings.qualityName(1280, 720, map))
    // A portrait rendition is named by its long side.
    assertEquals("480p", KinescopeMappings.qualityName(480, 854, map))
    assertEquals("360p", KinescopeMappings.qualityName(640, 360, map))
    assertEquals("360p", KinescopeMappings.qualityName(640, 360, emptyList()))
  }

  @Test
  fun downloadState() {
    assertEquals("queued", KinescopeMappings.downloadState(Download.STATE_QUEUED))
    assertEquals("queued", KinescopeMappings.downloadState(Download.STATE_RESTARTING))
    assertEquals("downloading", KinescopeMappings.downloadState(Download.STATE_DOWNLOADING))
    assertEquals("paused", KinescopeMappings.downloadState(Download.STATE_STOPPED))
    assertEquals("completed", KinescopeMappings.downloadState(Download.STATE_COMPLETED))
    assertEquals("failed", KinescopeMappings.downloadState(Download.STATE_FAILED))
    assertEquals("removed", KinescopeMappings.downloadState(Download.STATE_REMOVING))
    assertEquals("queued", KinescopeMappings.downloadState(99))
  }

  @Test
  fun downloadProgress() {
    assertEquals(0.42, KinescopeMappings.downloadProgress(Download.STATE_DOWNLOADING, 42), 1e-9)
    assertEquals(1.0, KinescopeMappings.downloadProgress(Download.STATE_COMPLETED, 0), 1e-9)
    assertEquals(0.0, KinescopeMappings.downloadProgress(Download.STATE_QUEUED, -1), 1e-9)
    assertEquals(1.0, KinescopeMappings.downloadProgress(Download.STATE_DOWNLOADING, 150), 1e-9)
  }

  @Test
  fun offlineLicenseUrl() {
    val url = "https://license.kinescope.io/v1/vod/id/acquire/widevine?token="
    assertEquals("${url}a%2Bb", KinescopeMappings.offlineLicenseUrl(url, "a+b", forDownload = true))
    assertEquals(url, KinescopeMappings.offlineLicenseUrl(url, "", forDownload = true))
    assertEquals(url, KinescopeMappings.offlineLicenseUrl(url, "t", forDownload = false))
    assertEquals("https://l?x=1", KinescopeMappings.offlineLicenseUrl(" https://l?x=1 ", "t", forDownload = true))
    assertNull(KinescopeMappings.offlineLicenseUrl(null, "t", forDownload = true))
    assertNull(KinescopeMappings.offlineLicenseUrl("  ", "t", forDownload = true))
  }

  @Test
  fun accentColor() {
    assertEquals("#FF0000", KinescopeMappings.accentColor(0xFFFF0000.toInt(), "#6161FC"))
    assertEquals("#00FF00", KinescopeMappings.accentColor(0x8000FF00.toInt(), "#6161FC"))
    assertEquals("#6161FC", KinescopeMappings.accentColor(null, "#6161FC"))
  }

  @Test
  fun userAgent() {
    assertEquals(
      "KinescopeReactNative/2.0.0 (Android 16; kotlin-kinescope-player 0.1.23)",
      KinescopeMappings.userAgent("2.0.0", "16", "0.1.23"),
    )
    assertEquals(
      "KinescopeReactNative/2.0.0 (Android unknown; kotlin-kinescope-player 0.1.23)",
      KinescopeMappings.userAgent("2.0.0", null, "0.1.23"),
    )
  }

  @Test
  fun normalizeEndpoint() {
    assertEquals("https://video.example.com/", KinescopeMappings.normalizeEndpoint("video.example.com"))
    assertEquals("https://video.example.com/", KinescopeMappings.normalizeEndpoint("https://video.example.com/"))
    assertEquals("http://localhost:8080/", KinescopeMappings.normalizeEndpoint("http://localhost:8080"))
  }

  @Test
  fun liveNotStarted() {
    val now = 1_800_000_000_000L
    assertEquals(true, KinescopeMappings.isLiveNotStarted("2027-12-02T09:33:39.070852Z", now))
    assertEquals(false, KinescopeMappings.isLiveNotStarted("2026-12-02T09:33:39Z", now))
    assertEquals(false, KinescopeMappings.isLiveNotStarted(null, now))
    assertEquals(false, KinescopeMappings.isLiveNotStarted("", now))
    assertEquals(false, KinescopeMappings.isLiveNotStarted("soon", now))
  }
}
