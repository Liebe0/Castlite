package com.castlite.protocol

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

/** Weather right now, for the TV's waiting screen. */
data class WeatherNow(val temperature: Int, val fahrenheit: Boolean, val symbol: String, val label: String) {
    val text: String get() = "$temperature°"
}

/**
 * Weather and town search from open-meteo.com, which is free and needs no account. Only the
 * town's coordinates are sent. Blocking; call from a background thread.
 */
object OpenMeteo {

    fun now(place: WeatherPlace, base: String = "https://api.open-meteo.com"): WeatherNow {
        val unit = if (place.fahrenheit) "&temperature_unit=fahrenheit" else ""
        val url = String.format(Locale.US, "%s/v1/forecast?latitude=%.3f&longitude=%.3f&current=temperature_2m,weather_code,is_day%s", base, place.latitude, place.longitude, unit)
        return parseNow(get(url), place.fahrenheit)
    }

    fun search(town: String, base: String = "https://geocoding-api.open-meteo.com"): List<WeatherPlace> =
        parsePlaces(get("$base/v1/search?count=8&format=json&name=" + URLEncoder.encode(town.trim(), "UTF-8")))

    fun parseNow(json: String, fahrenheit: Boolean): WeatherNow {
        val current = (Json.parseToJsonElement(json) as? JsonObject)?.get("current")?.jsonObject ?: throw IOException("No weather in the reply")
        val temperature = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: throw IOException("No temperature in the reply")
        val (symbol, label) = describe(current["weather_code"]?.jsonPrimitive?.intOrNull ?: -1, day = current["is_day"]?.jsonPrimitive?.intOrNull != 0)
        return WeatherNow(temperature.roundToInt(), fahrenheit, symbol, label)
    }

    /** "Lahore, Punjab, Pakistan". */
    fun parsePlaces(json: String): List<WeatherPlace> =
        (Json.parseToJsonElement(json) as? JsonObject)?.get("results")?.jsonArray.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            fun text(key: String) = o[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            WeatherPlace(
                name = listOfNotNull(text("name"), text("admin1"), text("country")).distinct().joinToString(", ").ifEmpty { return@mapNotNull null },
                latitude = o["latitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
                longitude = o["longitude"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null,
            )
        }

    /** WMO weather codes. */
    fun describe(code: Int, day: Boolean): Pair<String, String> = when (code) {
        0 -> (if (day) "☀" else "☾") to "Clear"
        1, 2 -> (if (day) "⛅" else "☁") to "Partly cloudy"
        3 -> "☁" to "Cloudy"
        45, 48 -> "☁" to "Fog"
        in 51..57 -> "☂" to "Drizzle"
        in 61..67, in 80..82 -> "☂" to "Rain"
        in 71..77, 85, 86 -> "❄" to "Snow"
        in 95..99 -> "⚡" to "Thunderstorm"
        else -> "" to ""
    }

    private fun get(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "CastLite")
        }
        try {
            if (conn.responseCode != 200) throw IOException("Weather service replied HTTP ${conn.responseCode}")
            return conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }
}
