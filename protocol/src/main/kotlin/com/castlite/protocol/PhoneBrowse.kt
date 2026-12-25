package com.castlite.protocol

import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Picking a video on the TV while the phone stays in your pocket. The phone tells the TV
 * where its library is ([Command.LinkPhone]); the TV then reads
 *
 * ```
 * GET  <url>/hello       is the phone there?
 * GET  <url>/videos      → PhoneVideos
 * GET  <url>/thumb/<id>  → JPEG
 * POST <url>/play/<id>   the phone casts that video to the TV
 * ```
 *
 * where `<url>` ends in a long random token, so only linked TVs can see the list.
 */
@Serializable
data class PhoneVideo(
    val id: Long,
    val name: String,
    val folder: String,
    val durationMs: Long = 0,
    /** Where it was stopped last time (0 = not started or finished). */
    val resumeMs: Long = 0,
)

@Serializable
data class PhoneVideos(val phone: String, val videos: List<PhoneVideo>)

/** The TV's side; blocking, call from a background thread. */
class PhoneBrowseClient(private val url: String) {

    fun isThere(): Boolean = try {
        request("hello", "GET", 2_500).isNotEmpty()
    } catch (e: IOException) {
        false
    }

    fun videos(): PhoneVideos = ReceiverProtocol.json.decodeFromString(PhoneVideos.serializer(), String(request("videos", "GET", 15_000), Charsets.UTF_8))

    fun play(id: Long) {
        request("play/$id", "POST", 10_000)
    }

    fun thumbUrl(id: Long) = "$url/thumb/$id"

    private fun request(path: String, method: String, timeoutMs: Int): ByteArray {
        val conn = (URL("$url/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 2_500
            readTimeout = timeoutMs
            useCaches = false
            if (method == "POST") setFixedLengthStreamingMode(0).also { doOutput = true }
        }
        try {
            if (method == "POST") conn.outputStream.close()
            if (conn.responseCode != 200) {
                val text = conn.errorStream?.use { String(it.readBytes(), Charsets.UTF_8) }
                throw IOException(text?.takeIf { it.isNotBlank() } ?: "The phone replied HTTP ${conn.responseCode}")
            }
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }
}

/** A town for the weather on the TV's waiting screen. */
@Serializable
data class WeatherPlace(val name: String, val latitude: Double, val longitude: Double, val fahrenheit: Boolean = false)

/** What's set up for the TV's waiting screen. */
@Serializable
data class AmbientInfo(val photos: Int = 0, val maxPhotos: Int = 0, val weather: WeatherPlace? = null)
