package com.castlite.tv.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackLabelsTest {
    @Test fun readableNames() {
        assertEquals("English", TrackLabels.of(1, "eng", null, channels = 2))
        assertEquals("Urdu · 5.1", TrackLabels.of(2, "ur", null, channels = 6))
        assertEquals("English · Commentary", TrackLabels.of(3, "en", "Commentary", channels = 2))
        assertEquals("English", TrackLabels.of(1, "en", "English"))
        assertEquals("English · Forced", TrackLabels.of(1, "en", null, forced = true))
    }

    @Test fun filesThatSayNothing() {
        assertEquals("Track 2", TrackLabels.of(2, "und", null, channels = 2))
        assertEquals("Track 1 · 5.1", TrackLabels.of(1, null, " ", channels = 6))
        assertEquals("Subtitle file", TrackLabels.of(1, "und", "Subtitle file"))
        assertNull(TrackLabels.languageName(""))
    }
}
