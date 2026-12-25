package com.castlite.tv.playback

import com.castlite.tv.playback.SeekGuard.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test

class SeekGuardTest {
    @Test fun aJumpThatArrivesIsFine() {
        val g = SeekGuard()
        g.onSeek(80_000)
        assertEquals(Verdict.OK, g.onReady(80_000))
        assertEquals(Verdict.OK, g.onReady(0)) // later buffering has nothing to do with it
    }

    @Test fun fallingBackToTheStartIsRetriedOnceThenReported() {
        val g = SeekGuard()
        g.onSeek(80_000)
        assertEquals(Verdict.RETRY, g.onReady(0))
        assertEquals(80_000, g.target)
        assertEquals(Verdict.GIVE_UP, g.onReady(200))
        assertEquals(Verdict.OK, g.onReady(400)) // and then left alone
    }

    @Test fun jumpingToTheStartOnPurposeIsNotAMiss() {
        val g = SeekGuard()
        g.onSeek(0)
        assertEquals(Verdict.OK, g.onReady(0))
        g.onSeek(6_000) // close enough: not worth reloading
        assertEquals(Verdict.OK, g.onReady(1_000))
    }
}
