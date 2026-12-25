package com.castlite.phone.cast

import com.castlite.phone.media.PreviewFrames
import com.castlite.phone.ui.screens.delayLabel
import com.castlite.phone.ui.screens.sleepLabel
import com.castlite.phone.ui.screens.speedLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    private fun at(positionMs: Long, state: PlayerState = PlayerState.PLAYING) = PlaybackStatus(state, positionMs = positionMs, durationMs = 600_000)

    @Test fun stopsWhenTheVideoEnds() {
        val t = SleepTimer.AfterCurrent("movie")
        assertFalse(t.isDue("movie", at(300_000)))
        assertTrue("just before the end", t.isDue("movie", at(599_000)))
        assertTrue("the TV already moved on", t.isDue("next", at(0)))
        assertTrue(t.isDue("movie", at(600_000, PlayerState.ENDED)))
        assertFalse("paused near the end: still watching", t.isDue("movie", at(599_000, PlayerState.PAUSED)))
        assertFalse("length not known yet", t.isDue("movie", PlaybackStatus(PlayerState.PLAYING)))
    }

    @Test fun labels() {
        assertEquals("Sleep", sleepLabel(null, 0))
        assertEquals("Sleep: 30 min", sleepLabel(SleepTimer.At(1_800_000), 0))
        assertEquals("Sleep: 1 min", sleepLabel(SleepTimer.At(1_800_000), 1_790_000))
        assertEquals("Normal", speedLabel(1f))
        assertEquals("2×", speedLabel(2f))
        assertEquals("1.25×", speedLabel(1.25f))
        assertEquals("0.50 s later", delayLabel(500))
        assertEquals("1.25 s earlier", delayLabel(-1_250))
    }

    @Test fun previewsAreSharedByNearbyPositions() {
        assertEquals(PreviewFrames.snap(60_100, 7_200_000), PreviewFrames.snap(60_900, 7_200_000))
        assertEquals(48_000, PreviewFrames.snap(60_100, 7_200_000)) // 2 h video: every 48 s
        assertEquals(4_000, PreviewFrames.snap(5_900, 60_000)) // 1 min clip: every 2 s
    }
}
