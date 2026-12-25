package com.castlite.tv.playback

/**
 * Checks that a jump really arrived (pure logic, unit-tested). If the player reports it is
 * playing from near the start although it was sent somewhere else, the jump is made again
 * another way, whatever the reason was.
 */
class SeekGuard {
    private var targetMs = -1L
    private var retried = false

    enum class Verdict { OK, RETRY, GIVE_UP }

    fun onSeek(targetMs: Long) {
        this.targetMs = targetMs
        retried = false
    }

    fun cancel() {
        targetMs = -1
    }

    /** The player is ready again after a jump and reports [positionMs]. */
    fun onReady(positionMs: Long): Verdict {
        val target = targetMs
        if (target < 0) return Verdict.OK
        val fellBack = positionMs < NEAR_START_MS && target - positionMs > MISS_MS
        return when {
            !fellBack -> Verdict.OK.also { cancel() }
            retried -> Verdict.GIVE_UP.also { cancel() }
            else -> Verdict.RETRY.also { retried = true }
        }
    }

    val target: Long get() = targetMs

    private companion object {
        const val NEAR_START_MS = 5_000L
        const val MISS_MS = 8_000L
    }
}
