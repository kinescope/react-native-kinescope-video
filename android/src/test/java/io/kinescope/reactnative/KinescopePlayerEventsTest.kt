package io.kinescope.reactnative

import org.junit.Assert.assertEquals
import org.junit.Test

class KinescopePlayerEventsTest {

  @Test
  fun qualityNameFromQualityMap() {
    val map = listOf("1080p" to 1080, "720p" to 720, "480p" to 854)
    assertEquals("720p", qualityName(1280, 720, map))
    // A portrait rendition is named by its long side.
    assertEquals("480p", qualityName(480, 854, map))
    assertEquals("360p", qualityName(640, 360, map))
    assertEquals("360p", qualityName(640, 360, emptyList()))
  }
}
