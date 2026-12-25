package com.castlite.tv.ambient

import android.content.SharedPreferences
import com.castlite.protocol.AmbientInfo
import com.castlite.protocol.OpenMeteo
import com.castlite.protocol.ReceiverProtocol
import com.castlite.protocol.WeatherNow
import com.castlite.protocol.WeatherPlace
import com.castlite.tv.TvLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The photos and weather of the waiting screen. Photos are stored on the TV, so the phone can be off. */
class AmbientStore(private val dir: File, private val prefs: SharedPreferences, private val maxPhotos: Int = MAX_PHOTOS) {

    private val _photos = MutableStateFlow(list())
    val photos: StateFlow<List<File>> = _photos.asStateFlow()

    private val _place = MutableStateFlow(
        prefs.getString(KEY_PLACE, null)?.let { runCatching { ReceiverProtocol.json.decodeFromString(WeatherPlace.serializer(), it) }.getOrNull() },
    )
    val place: StateFlow<WeatherPlace?> = _place.asStateFlow()

    private val _weather = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = _weather.asStateFlow()

    fun info() = AmbientInfo(_photos.value.size, maxPhotos, _place.value)

    @Synchronized
    fun add(jpeg: ByteArray): AmbientInfo {
        check(_photos.value.size < maxPhotos) { "The waiting screen holds $maxPhotos photos. Remove the old ones first." }
        check(jpeg.size > 3 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) { "That isn't a JPEG photo" }
        dir.mkdirs()
        val next = (_photos.value.mapNotNull { it.nameWithoutExtension.toIntOrNull() }.maxOrNull() ?: 0) + 1
        val tmp = File(dir, "$next.tmp").apply { writeBytes(jpeg) }
        check(tmp.renameTo(File(dir, "%05d.jpg".format(next)))) { "The TV couldn't save the photo" }
        _photos.value = list()
        return info()
    }

    @Synchronized
    fun clear(): AmbientInfo {
        dir.listFiles()?.forEach { it.delete() }
        _photos.value = list()
        return info()
    }

    fun setPlace(place: WeatherPlace?) {
        prefs.edit().apply {
            if (place == null) remove(KEY_PLACE) else putString(KEY_PLACE, ReceiverProtocol.json.encodeToString(WeatherPlace.serializer(), place))
        }.apply()
        _weather.value = null
        _place.value = place
    }

    /** Keeps the weather fresh while a town is set. */
    fun watchWeather(scope: CoroutineScope, fetch: (WeatherPlace) -> WeatherNow = { OpenMeteo.now(it) }) = scope.launch {
        _place.collectLatest { place ->
            var failures = 0
            while (place != null && isActive) {
                val report = try {
                    withContext(Dispatchers.IO) { fetch(place) }
                } catch (e: Exception) {
                    TvLog.log("weather", "No weather: ${e.message}")
                    null
                }
                if (report != null) _weather.value = report
                failures = if (report != null) 0 else failures + 1
                if (failures >= 4) _weather.value = null // hours old: better none than wrong
                delay(if (report != null) 30 * 60_000L else 5 * 60_000L)
            }
        }
    }

    private fun list(): List<File> = dir.listFiles { f -> f.extension == "jpg" }?.sortedBy { it.name }.orEmpty()

    companion object {
        const val MAX_PHOTOS = 60
        private const val KEY_PLACE = "place"
    }
}
