package com.castlite.protocol

import org.junit.Assert.assertEquals
import org.junit.Test

class TitlesTest {
    private fun check(vararg pairs: Pair<String, String>) = pairs.forEach { (file, title) ->
        assertEquals(title, Titles.pretty(file))
        assertEquals("already pretty: $title", title, Titles.pretty(title))
    }

    @Test fun cameraAndMessengerNames() = check(
        "PXL_20261130_183015.mp4" to "30 Nov 2026, 18:30",
        "PXL_20261130_183015123.TS.mp4" to "30 Nov 2026, 18:30",
        "20240105_090203.mp4" to "5 Jan 2024, 09:02",
        "Screenshot_2024-01-05-09-02-03.png" to "5 Jan 2024, 09:02",
        "VID-20240115-WA0003.mp4" to "WhatsApp video, 15 Jan 2024",
    )

    @Test fun downloadedFilms() = check(
        "The.Long.Road.2024.1080p.WEB-DL.x264.mkv" to "The Long Road (2024)",
        "Some.Show.S01E02.720p.mkv" to "Some Show S01E02",
        "my_holiday_film.mp4" to "my holiday film",
        "2012.2009.720p.mkv" to "2012 (2009)",
    )

    @Test fun namesThatAreFineStayAsTheyAre() = check(
        "Summer in Lisbon.mp4" to "Summer in Lisbon",
        "Road trip playlist – 01.mp3" to "Road trip playlist – 01",
        "عید مبارک.mp4" to "عید مبارک",
        "Dr. Who vs. St. John.mkv" to "Dr. Who vs. St. John",
        "clip" to "clip",
        "99999999_999999.mp4" to "99999999 999999",
    )
}
