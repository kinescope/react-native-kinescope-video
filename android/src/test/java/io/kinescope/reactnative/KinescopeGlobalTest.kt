package io.kinescope.reactnative

import org.junit.Assert.assertEquals
import org.junit.Test

class KinescopeGlobalTest {

  @Test
  fun userAgent() {
    assertEquals(
      "KinescopeReactNative/2.0.0 (Android 16; kotlin-kinescope-player 0.1.23)",
      kinescopeUserAgent("2.0.0", "16", "0.1.23"),
    )
    assertEquals(
      "KinescopeReactNative/2.0.0 (Android unknown; kotlin-kinescope-player 0.1.23)",
      kinescopeUserAgent("2.0.0", null, "0.1.23"),
    )
  }

  @Test
  fun normalizeEndpoint() {
    assertEquals("https://video.example.com/", normalizeEndpoint("video.example.com"))
    assertEquals("https://video.example.com/", normalizeEndpoint("https://video.example.com/"))
    assertEquals("http://localhost:8080/", normalizeEndpoint("http://localhost:8080"))
  }
}
