package io.kinescope.reactnative.downloads

import androidx.media3.exoplayer.offline.Download
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KinescopeDownloadsTest {

  @Test
  fun downloadState() {
    assertEquals("queued", downloadState(Download.STATE_QUEUED))
    assertEquals("queued", downloadState(Download.STATE_RESTARTING))
    assertEquals("downloading", downloadState(Download.STATE_DOWNLOADING))
    assertEquals("paused", downloadState(Download.STATE_STOPPED))
    assertEquals("completed", downloadState(Download.STATE_COMPLETED))
    assertEquals("failed", downloadState(Download.STATE_FAILED))
    assertEquals("removed", downloadState(Download.STATE_REMOVING))
    assertEquals("queued", downloadState(99))
  }

  @Test
  fun downloadProgress() {
    assertEquals(0.42, downloadProgress(Download.STATE_DOWNLOADING, 42), 1e-9)
    assertEquals(1.0, downloadProgress(Download.STATE_COMPLETED, 0), 1e-9)
    assertEquals(0.0, downloadProgress(Download.STATE_QUEUED, -1), 1e-9)
    assertEquals(1.0, downloadProgress(Download.STATE_DOWNLOADING, 150), 1e-9)
  }

  @Test
  fun offlineLicenseUrl() {
    val url = "https://license.kinescope.io/v1/vod/id/acquire/widevine?token="
    assertEquals("${url}a%2Bb", offlineLicenseUrl(url, "a+b", forDownload = true))
    assertEquals(url, offlineLicenseUrl(url, "", forDownload = true))
    assertEquals(url, offlineLicenseUrl(url, "t", forDownload = false))
    assertEquals("https://l?x=1", offlineLicenseUrl(" https://l?x=1 ", "t", forDownload = true))
    assertNull(offlineLicenseUrl(null, "t", forDownload = true))
    assertNull(offlineLicenseUrl("  ", "t", forDownload = true))
  }
}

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
