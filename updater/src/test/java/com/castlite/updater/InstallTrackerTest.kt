package com.castlite.updater

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallTrackerTest {
    @Test fun aLostDialogCanBeBroughtBackByTheUser() {
        val t = InstallTracker()
        assertTrue(t.mayStart(1_000, userInitiated = false))
        t.start(1_000); t.onSession(7)
        assertFalse("still handing over", t.mayStart(2_000, userInitiated = true))
        t.onDialog() // then the user presses Home: Android reports nothing
        assertFalse("no second dialog by itself", t.mayStart(5_000, userInitiated = false))
        assertTrue("OK on the remote brings it back", t.mayStart(5_000, userInitiated = true))
    }

    @Test fun resultsOfReplacedAttemptsAreIgnored() {
        val t = InstallTracker()
        t.start(1_000); t.onSession(7); t.onDialog()
        t.start(2_000); t.onSession(8)
        assertFalse("cancelling the old one isn't the user saying no", t.finish(7))
        assertTrue(t.inProgress(3_000))
        assertTrue(t.finish(8))
        assertFalse(t.inProgress(3_000))
    }

    @Test fun anAttemptThatNeverReportsBackExpires() {
        val t = InstallTracker(timeoutMs = 60_000)
        t.start(1_000)
        assertFalse(t.mayStart(30_000, false))
        assertTrue(t.mayStart(61_000, false))
    }
}
