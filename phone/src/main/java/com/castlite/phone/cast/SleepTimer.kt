package com.castlite.phone.cast

/** When the sleep timer stops the TV. Works with every kind of TV, since the phone does the stopping. */
sealed interface SleepTimer {

    /** At a clock time ("in 30 minutes"). */
    data class At(val timeMs: Long) : SleepTimer

    /** When the video that's playing now ends (pure logic, unit-tested). */
    data class AfterCurrent(val mediaId: String) : SleepTimer {
        fun isDue(currentId: String?, status: PlaybackStatus): Boolean =
            currentId != mediaId ||
                status.state == PlayerState.ENDED ||
                // Just before the end, so the next video (or a repeat) never starts.
                (status.state == PlayerState.PLAYING && status.durationMs > 0 && status.durationMs - status.positionMs < LAST_MOMENT_MS)
    }

    private companion object {
        /** The TV is asked once a second; stop within the last second or two. */
        const val LAST_MOMENT_MS = 1_500L
    }
}
