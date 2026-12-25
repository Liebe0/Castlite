package com.castlite.tv.playback

/**
 * Turns presses of ◀ ▶ on the remote into jumps (pure logic, unit-tested).
 *
 * One press is 10 seconds. Holding the key moves on in ever larger steps, and quick
 * presses add up. The video itself only jumps once the key is released, so holding it
 * for a few seconds costs one jump instead of dozens.
 */
class SkipControl {
    private var pressedAtMs = 0L
    private var lastStepAtMs = 0L

    /** Where the video will jump to, or null when nothing is being skipped. */
    var targetMs: Long? = null
        private set

    /**
     * A key-down event. [repeat] is true for the automatic repeats while the key is held.
     * Returns the new target.
     */
    fun onPress(direction: Int, repeat: Boolean, positionMs: Long, durationMs: Long, nowMs: Long): Long {
        if (!repeat || pressedAtMs == 0L) pressedAtMs = nowMs
        val from = targetMs ?: positionMs
        if (repeat && nowMs - lastStepAtMs < REPEAT_EVERY_MS) return from.also { targetMs = it }
        lastStepAtMs = nowMs
        val max = if (durationMs > 0) (durationMs - END_MARGIN_MS).coerceAtLeast(0) else Long.MAX_VALUE
        val next = (from + direction * stepFor(nowMs - pressedAtMs)).coerceIn(0, max)
        targetMs = next
        return next
    }

    /** The jump was made (or cancelled). */
    fun clear() {
        targetMs = null
        pressedAtMs = 0
        lastStepAtMs = 0
    }

    companion object {
        /** Remotes repeat a held key up to 20 times a second; use at most 5 of those. */
        const val REPEAT_EVERY_MS = 200L
        /** Skipping never runs into the very end, which would finish the video. */
        const val END_MARGIN_MS = 2_000L

        /** How far one step goes after holding the key for [heldMs]. */
        fun stepFor(heldMs: Long): Long = when {
            heldMs < 1_500 -> 10_000
            heldMs < 4_000 -> 30_000
            heldMs < 8_000 -> 60_000
            else -> 120_000
        }
    }
}
