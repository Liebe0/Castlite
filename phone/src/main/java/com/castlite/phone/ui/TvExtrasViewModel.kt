package com.castlite.phone.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castlite.phone.cast.BrowseShare
import com.castlite.phone.cast.CastDevice
import com.castlite.phone.cast.CastManager
import com.castlite.phone.cast.CastProtocol
import com.castlite.phone.media.LibraryAccess
import com.castlite.phone.media.MediaKind
import com.castlite.phone.media.PhoneLibrary
import com.castlite.phone.media.PhotoShrinker
import com.castlite.protocol.AmbientInfo
import com.castlite.protocol.Command
import com.castlite.protocol.OpenMeteo
import com.castlite.protocol.ReceiverClient
import com.castlite.protocol.WeatherPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class TvExtrasUiState(
    val tv: CastDevice? = null,
    val loading: Boolean = true,
    /** Why nothing can be changed (TV off, old TV app…), or null. */
    val problem: String? = null,
    val ambient: AmbientInfo = AmbientInfo(),
    val browse: Boolean = false,
    /** "Sending photo 3 of 12…" */
    val progress: String? = null,
    val message: String? = null,
    val town: String = "",
    val places: List<WeatherPlace> = emptyList(),
    val searching: Boolean = false,
)

/** "TV extras": browsing with the remote, the waiting screen's photos and weather, casting from a computer. */
class TvExtrasViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(TvExtrasUiState())
    val state: StateFlow<TvExtrasUiState> = _state.asStateFlow()
    private var search: Job? = null

    init {
        viewModelScope.launch { BrowseShare.enabled.collect { on -> _state.update { it.copy(browse = on) } } }
    }

    private fun client(): ReceiverClient? = _state.value.tv?.let { ReceiverClient(it.host, it.receiverPort, readTimeoutMs = 20_000) }

    /** Call when the screen opens. */
    fun refresh() {
        val tv = CastManager.selectedDevice.value?.takeIf { it.protocol == CastProtocol.CASTLITE }
        _state.update { it.copy(tv = tv, loading = tv != null, problem = if (tv == null) "Choose a TV that runs the CastLite TV app first." else null, message = null) }
        val client = client() ?: return
        viewModelScope.launch {
            try {
                val (info, ambient) = withContext(Dispatchers.IO) { client.info().let { it to if (it.extras) client.ambient() else null } }
                _state.update {
                    if (ambient == null) it.copy(loading = false, problem = "${info.name} has an older CastLite TV app. It updates itself; open it on the TV to do that now.")
                    else it.copy(loading = false, ambient = ambient)
                }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, problem = "Can't reach ${tv?.name}. Is it on?") }
            }
        }
    }

    val canSeeVideos: Boolean get() = PhoneLibrary(getApplication()).access(MediaKind.VIDEO) != LibraryAccess.NONE

    fun setBrowse(on: Boolean) {
        if (on && !canSeeVideos) return say("Allow CastLite to see your videos first.")
        BrowseShare.setEnabled(on)
    }

    fun addPhotos(uris: List<Uri>) {
        val client = client() ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var sent = 0
            var problem: String? = null
            for ((i, uri) in uris.withIndex()) {
                _state.update { it.copy(progress = "Sending photo ${i + 1} of ${uris.size}…", message = null) }
                try {
                    val info = withContext(Dispatchers.IO) { client.addAmbientPhoto(PhotoShrinker.jpeg(getApplication(), uri)) }
                    sent++
                    _state.update { it.copy(ambient = info) }
                } catch (e: Exception) {
                    problem = e.message ?: "A photo couldn't be sent"
                    if (sent == 0 || _state.value.ambient.let { it.photos >= it.maxPhotos }) break
                }
            }
            _state.update { it.copy(progress = null, message = problem ?: if (sent == 1) "1 photo added" else "$sent photos added") }
        }
    }

    fun clearPhotos() = onTv("Photos removed") { it.clearAmbientPhotos() }

    fun setTown(text: String) {
        _state.update { it.copy(town = text, message = null) }
        search?.cancel()
        if (text.trim().length < 2) return _state.update { it.copy(places = emptyList(), searching = false) }
        search = viewModelScope.launch {
            kotlinx.coroutines.delay(450) // while typing
            _state.update { it.copy(searching = true) }
            try {
                val found = withContext(Dispatchers.IO) { OpenMeteo.search(text) }
                _state.update { it.copy(places = found, searching = false, message = if (found.isEmpty()) "No town called \"${text.trim()}\"" else null) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(searching = false, message = "Couldn't search: is the phone online?") }
            }
        }
    }

    fun setPlace(place: WeatherPlace?) {
        _state.update { it.copy(town = "", places = emptyList()) }
        onTv(if (place == null) "Weather switched off" else "Weather for ${place.name}") {
            it.send(Command.SetWeather(place))
            it.ambient()
        }
    }

    private fun onTv(done: String, action: (ReceiverClient) -> AmbientInfo) {
        val client = client() ?: return
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.IO) { action(client) }
                _state.update { it.copy(ambient = info, message = done) }
            } catch (e: Exception) {
                say(e.message ?: "The TV didn't answer")
            }
        }
    }

    private fun say(text: String) = _state.update { it.copy(message = text) }
}
