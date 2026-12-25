package com.castlite.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class OpenMeteoTest {
    @Test fun readsTheWeather() {
        val json = """{"latitude":31.5,"longitude":74.375,"timezone":"GMT","current_units":{"temperature_2m":"°C"},"current":{"time":"2026-12-25T10:00","interval":900,"temperature_2m":18.6,"weather_code":2,"is_day":1}}"""
        assertEquals(WeatherNow(19, false, "⛅", "Partly cloudy"), OpenMeteo.parseNow(json, fahrenheit = false))
        assertEquals("☾", OpenMeteo.describe(0, day = false).first)
        assertEquals("Rain", OpenMeteo.describe(63, day = true).second)
        assertTrue(runCatching { OpenMeteo.parseNow("""{"error":true}""", false) }.isFailure)
    }

    @Test fun readsTowns() {
        val json = """{"results":[{"id":1,"name":"Lahore","latitude":31.558,"longitude":74.35071,"country":"Pakistan","admin1":"Punjab"},{"id":2,"name":"Singapore","latitude":1.28,"longitude":103.85,"country":"Singapore"},{"name":"No position"}]}"""
        assertEquals(listOf(WeatherPlace("Lahore, Punjab, Pakistan", 31.558, 74.35071), WeatherPlace("Singapore", 1.28, 103.85)), OpenMeteo.parsePlaces(json))
        assertEquals(emptyList<WeatherPlace>(), OpenMeteo.parsePlaces("""{"generationtime_ms":0.5}"""))
    }

    /** Only with LIVE=1: asks the real service. */
    @Test fun liveService() {
        assumeTrue(System.getenv("LIVE") == "1")
        val place = OpenMeteo.search("Lahore").first()
        val now = OpenMeteo.now(place)
        println("LIVE ${place.name}: ${now.symbol} ${now.text} ${now.label}")
        assertTrue(now.temperature in -30..60)
    }
}
