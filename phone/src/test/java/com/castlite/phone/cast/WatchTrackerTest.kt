package com.castlite.phone.cast

import com.castlite.phone.cast.WatchTracker.Action
import com.castlite.phone.media.CastMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchTrackerTest {
    private fun film(n: Int, mime: String = "video/mp4") = CastMedia("id$n", "content://v/$n", "Film $n", "f$n.mp4", mime, 100)
    private val queue = listOf(film(0), film(1), film(2))
    private val hour = 3_600_000L
    private fun st(state: PlayerState, index: Int, positionMs: Long) = PlaybackStatus(state, index, positionMs, hour)

    @Test fun skippingAHalfWatchedFilmKeepsItsPlace() {
        val t = WatchTracker(queue, 0, 0)
        t.onStatus(st(PlayerState.PLAYING, 0, 1_200_000), 10_000)
        assertEquals("not due yet", emptyList<Action>(), t.onStatus(st(PlayerState.PLAYING, 0, 1_203_000), 13_000))
        val actions = t.onStatus(st(PlayerState.LOADING, 1, 0), 14_000)
        assertEquals("saved at the last moment, not forgotten", listOf(Action.Save(queue[0], 1_203_000, hour)), actions)
    }

    @Test fun aFinishedFilmIsForgotten() {
        val t = WatchTracker(queue, 0, 0)
        t.onStatus(st(PlayerState.PLAYING, 0, hour - 1_500), 10_000)
        assertEquals(listOf(Action.Forget(queue[0])), t.onStatus(st(PlayerState.LOADING, 1, 0), 11_000))
    }

    @Test fun theEndOfTheQueueOnlyForgetsTheLastFilm() {
        val t = WatchTracker(queue, 2, 0)
        t.onStatus(st(PlayerState.PLAYING, 2, hour - 1_000), 10_000)
        // The TV is idle again and reports index 0; film 0 must keep its place.
        assertEquals(listOf(Action.Forget(queue[2])), t.onStatus(st(PlayerState.ENDED, 0, 0), 12_000))
        assertEquals(2, t.currentIndex)
    }

    @Test fun retryStartsWhereItWasMeantTo() {
        val t = WatchTracker(queue, 1, 2_700_000) // resume at 45:00, but the TV is off
        assertEquals(2_700_000, t.retryPosition(0))
        t.onStatus(st(PlayerState.LOADING, 1, 0), 1_000)
        assertEquals(2_700_000, t.retryPosition(0))
        t.onStatus(st(PlayerState.PLAYING, 1, 2_705_000), 2_000)
        assertEquals("the TV's own report counts once it plays", 2_800_000, t.retryPosition(2_800_000))
        assertEquals("a dead connection reports nothing", 2_705_000, t.retryPosition(0))
    }

    @Test fun photosAndWebLinksAreNotRemembered() {
        val t = WatchTracker(listOf(film(0, "image/jpeg"), film(1).copy(contentUri = "https://x/y.mp4")), 0, 0)
        assertTrue(t.onStatus(st(PlayerState.PLAYING, 0, 5_000), 10_000).isEmpty())
        assertTrue(t.onStatus(st(PlayerState.PLAYING, 1, 5_000), 20_000).isEmpty())
    }
}
