package com.castlite.phone.cast

import com.castlite.phone.data.ResumePolicy
import com.castlite.phone.media.CastMedia
import com.castlite.phone.media.MediaKind

/**
 * Follows one cast and decides which positions to remember (pure logic, unit-tested).
 *
 * A position is only forgotten when the video really reached its end. Skipping to another
 * video half-way keeps the place in the first one.
 */
class WatchTracker(private val queue: List<CastMedia>, private val startIndex: Int, private val startPositionMs: Long) {

    sealed interface Action {
        data class Save(val media: CastMedia, val positionMs: Long, val durationMs: Long) : Action
        data class Forget(val media: CastMedia) : Action
    }

    private var index = startIndex
    private var positionMs = 0L
    private var durationMs = 0L
    private var lastSaveMs = 0L
    private var reachedPlaying = false

    /** What to remember after the TV reported [st]. */
    fun onStatus(st: PlaybackStatus, nowMs: Long): List<Action> {
        val actions = mutableListOf<Action>()
        if (st.state == PlayerState.ENDED) {
            // An idle TV has no current item, so its index means nothing here.
            rememberable(index)?.let { actions += Action.Forget(it) }
            return actions
        }
        if (st.state == PlayerState.IDLE || st.state == PlayerState.CONNECTING) return actions
        if (st.index != index && st.state != PlayerState.ERROR) {
            if (ResumePolicy.isFinished(positionMs, durationMs)) rememberable(index)?.let { actions += Action.Forget(it) }
            else if (positionMs > 0) rememberable(index)?.let { actions += Action.Save(it, positionMs, durationMs) }
            index = st.index
            positionMs = 0
            durationMs = 0
            lastSaveMs = 0
        }
        if (st.state == PlayerState.PLAYING || st.state == PlayerState.PAUSED) {
            if (st.positionMs > 0) reachedPlaying = true
            positionMs = st.positionMs
            durationMs = st.durationMs
            if (nowMs - lastSaveMs > SAVE_EVERY_MS) {
                rememberable(index)?.let { actions += Action.Save(it, st.positionMs, st.durationMs) }
                lastSaveMs = nowMs
            }
        }
        return actions
    }

    /** Which item was on the TV, also after it went idle. */
    val currentIndex: Int get() = index

    /** Where "Retry" should start: where it was, or where it was meant to start if it never got going. */
    fun retryPosition(reportedMs: Long): Long = when {
        !reachedPlaying && index == startIndex -> startPositionMs
        reportedMs > 0 -> reportedMs
        else -> positionMs
    }

    private fun rememberable(i: Int): CastMedia? = queue.getOrNull(i)?.takeIf { !it.isRemote && it.kind != MediaKind.IMAGE }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
    }
}
