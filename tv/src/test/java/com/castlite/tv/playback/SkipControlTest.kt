package com.castlite.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipControlTest {
    private val hour = 3_600_000L

    @Test fun onePressIsTenSeconds() {
        val s = SkipControl()
        assertEquals(70_000, s.onPress(1, repeat = false, positionMs = 60_000, durationMs = hour, nowMs = 1_000))
        s.clear()
        assertEquals(50_000, s.onPress(-1, repeat = false, positionMs = 60_000, durationMs = hour, nowMs = 5_000))
    }

    @Test fun quickPressesAddUp() {
        val s = SkipControl()
        s.onPress(1, false, 60_000, hour, 1_000)
        s.onPress(1, false, 60_100, hour, 1_200)
        assertEquals(90_000, s.onPress(1, false, 60_200, hour, 1_400))
        assertEquals(80_000, s.onPress(-1, false, 60_300, hour, 1_600)) // one too many: step back
    }

    @Test fun holdingSpeedsUp() {
        fun distanceAfter(heldMs: Long): Long {
            val s = SkipControl()
            s.onPress(1, false, 0, 10 * hour, 1_000)
            var t = 1_000L
            while (t < 1_000 + heldMs) { t += 50; s.onPress(1, true, 0, 10 * hour, t) } // remotes repeat every 50 ms
            return s.targetMs!!
        }
        val two = distanceAfter(2_000)
        val five = distanceAfter(5_000)
        assertTrue("2 s: $two", two in 90_000..200_000)
        assertTrue("5 s: $five", five in 500_000..1_000_000)
        assertTrue(distanceAfter(5_000) - distanceAfter(4_000) > distanceAfter(2_000) - distanceAfter(1_000))
    }

    @Test fun staysInsideTheVideo() {
        val s = SkipControl()
        assertEquals(0, s.onPress(-1, false, 4_000, hour, 1_000))
        s.clear()
        assertEquals(hour - SkipControl.END_MARGIN_MS, s.onPress(1, false, hour - 3_000, hour, 1_000))
        s.clear()
        assertNull(s.targetMs)
    }
}
