package com.castlite.updater

/** Follows one hand-over to Android's installer (pure logic, unit-tested). */
internal class InstallTracker(private val timeoutMs: Long = 10 * 60_000L) {
    private var startedMs = 0L
    private var dialogShown = false

    /** The installer session in use, or -1. */
    var sessionId = -1
        private set

    fun start(nowMs: Long) {
        startedMs = nowMs
        dialogShown = false
        sessionId = -1
    }

    fun onSession(id: Int) {
        sessionId = id
    }

    /** Android's "Update this app?" dialog is on screen. It can vanish (Home key) without telling us. */
    fun onDialog() {
        dialogShown = true
    }

    /** The result of session [id]; false if it belongs to an attempt that was already replaced. */
    fun finish(id: Int): Boolean {
        if (sessionId != -1 && id != -1 && id != sessionId) return false
        startedMs = 0
        dialogShown = false
        sessionId = -1
        return true
    }

    fun inProgress(nowMs: Long): Boolean = startedMs > 0 && nowMs - startedMs < timeoutMs

    /** May a new attempt start? The user may always bring back a dialog that got lost. */
    fun mayStart(nowMs: Long, userInitiated: Boolean): Boolean = !inProgress(nowMs) || (userInitiated && dialogShown)
}
