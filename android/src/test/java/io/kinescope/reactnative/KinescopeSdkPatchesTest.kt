package io.kinescope.reactnative

import org.junit.Assert.assertEquals
import org.junit.Test

class KinescopeSdkPatchesTest {

  @Test
  fun liveNotStarted() {
    val now = 1_800_000_000_000L
    assertEquals(true, isLiveNotStarted("2027-12-02T09:33:39.070852Z", now))
    assertEquals(false, isLiveNotStarted("2026-12-02T09:33:39Z", now))
    assertEquals(false, isLiveNotStarted(null, now))
    assertEquals(false, isLiveNotStarted("", now))
    assertEquals(false, isLiveNotStarted("soon", now))
  }
}
