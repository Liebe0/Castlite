package com.castlite.tv.browse

import android.content.SharedPreferences
import android.view.KeyEvent
import com.castlite.protocol.PhoneBrowseClient
import com.castlite.protocol.PhoneVideo
import com.castlite.tv.TvLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the browse screen shows. */
data class BrowseUi(
    /** The linked phone's name, or null if no phone lets this TV browse it. */
    val phone: String? = null,
    /** The phone answered recently. */
    val reachable: Boolean = false,
    val open: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val all: List<PhoneVideo> = emptyList(),
    val tab: Int = 0,
    /** Highlighted video, or -1 while the folder tabs are highlighted. */
    val selected: Int = 0,
    /** The video the phone was just asked to play. */
    val starting: Long? = null,
) {
    val tabs: List<String> = BrowseTabs.of(all)
    val videos: List<PhoneVideo> = BrowseTabs.videos(all, tabs.getOrNull(tab))
}

/** Folder tabs (pure logic, unit-tested): what was started, everything, then the folders by size. */
object BrowseTabs {
    const val CONTINUE = "Continue watching"
    const val ALL = "All videos"

    fun of(all: List<PhoneVideo>): List<String> {
        val folders = all.groupingBy { it.folder }.eachCount().entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() }).map { it.key }
        return listOfNotNull(CONTINUE.takeIf { all.any { it.resumeMs > 0 } }, ALL) + if (folders.size > 1) folders else emptyList()
    }

    fun videos(all: List<PhoneVideo>, tab: String?): List<PhoneVideo> = when (tab) {
        null, ALL -> all
        CONTINUE -> all.filter { it.resumeMs > 0 }
        else -> all.filter { it.folder == tab }
    }
}

/** Moves the highlight in a grid of [COLUMNS] (pure logic, unit-tested). */
object BrowseGrid {
    const val COLUMNS = 4

    /** The new index for a D-pad key; -1 = up to the tabs. */
    fun move(selected: Int, count: Int, keyCode: Int): Int {
        if (count == 0) return -1
        if (selected < 0) return if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) 0 else -1
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (selected % COLUMNS == 0) selected else selected - 1
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (selected % COLUMNS == COLUMNS - 1) selected else (selected + 1).coerceAtMost(count - 1)
            KeyEvent.KEYCODE_DPAD_UP -> if (selected < COLUMNS) -1 else selected - COLUMNS
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val lastRow = (count - 1) / COLUMNS
                if (selected / COLUMNS == lastRow) selected else (selected + COLUMNS).coerceAtMost(count - 1)
            }
            else -> selected
        }
    }
}

/**
 * The linked phone's videos on the TV: pick one with the remote and the phone casts it,
 * while it stays in your pocket. The link is remembered across restarts.
 */
class PhoneBrowser(
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    private val clientFor: (String) -> PhoneBrowseClient = ::PhoneBrowseClient,
) {
    private var url: String? = prefs.getString(KEY_URL, null)
    private val _ui = MutableStateFlow(BrowseUi(phone = prefs.getString(KEY_NAME, null)?.takeIf { url != null }))
    val ui: StateFlow<BrowseUi> = _ui.asStateFlow()
    private var checking: Job? = null
    private var loading: Job? = null
    private var playing: Job? = null

    /** The phone switched browsing on ([url] set) or off. Main thread. */
    fun link(name: String, url: String?) {
        TvLog.log("browse", if (url != null) "Linked to $name" else "$name switched browsing off")
        this.url = url
        prefs.edit().apply { if (url == null) { remove(KEY_URL); remove(KEY_NAME) } else { putString(KEY_URL, url); putString(KEY_NAME, name) } }.apply()
        _ui.value = if (url == null) BrowseUi() else _ui.value.copy(phone = name, reachable = true)
    }

    /** Is the phone at home and awake? Called now and then while the waiting screen is shown. */
    fun check() {
        val url = url ?: return
        if (checking?.isActive == true) return
        checking = scope.launch {
            val there = withContext(Dispatchers.IO) { clientFor(url).isThere() }
            _ui.update { it.copy(reachable = there) }
        }
    }

    fun thumbUrl(video: PhoneVideo): String? = url?.let { clientFor(it).thumbUrl(video.id) }

    fun open() {
        if (url == null) return
        _ui.update { it.copy(open = true, error = null, starting = null) }
        refresh()
    }

    /** Playback ended and the list is shown again: positions may have changed. */
    fun refresh() {
        val url = url ?: return
        loading?.cancel()
        loading = scope.launch {
            _ui.update { it.copy(loading = true, starting = null) }
            try {
                val list = withContext(Dispatchers.IO) { clientFor(url).videos() }
                _ui.update { old ->
                    // Stay on the same tab and video if they still exist.
                    val tabName = old.tabs.getOrNull(old.tab).takeIf { old.all.isNotEmpty() }
                    val videoId = old.videos.getOrNull(old.selected)?.id
                    val next = old.copy(all = list.videos, loading = false, error = null, reachable = true, phone = list.phone)
                    val tab = next.tabs.indexOf(tabName).coerceAtLeast(0)
                    val shown = BrowseTabs.videos(next.all, next.tabs.getOrNull(tab))
                    next.copy(tab = tab, selected = shown.indexOfFirst { it.id == videoId }.coerceAtLeast(0))
                }
            } catch (e: Exception) {
                TvLog.log("browse", "List failed: ${e.message}")
                _ui.update { it.copy(loading = false, reachable = false, error = "Can't reach ${it.phone}. Is it at home and on Wi-Fi?") }
            }
        }
    }

    fun close() {
        loading?.cancel()
        playing?.cancel()
        _ui.update { it.copy(open = false, error = null, starting = null) }
    }

    /** Remote keys while the list is open; true if used. */
    fun handleKey(keyCode: Int): Boolean {
        val s = _ui.value
        when (keyCode) {
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> close()
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY ->
                when {
                    s.error != null -> refresh()
                    s.selected >= 0 -> s.videos.getOrNull(s.selected)?.let { play(it) }
                }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val step = if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                _ui.update {
                    if (it.selected < 0) it.copy(tab = (it.tab + step).coerceIn(it.tabs.indices)) else it.copy(selected = BrowseGrid.move(it.selected, it.videos.size, keyCode))
                }
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(selected = BrowseGrid.move(it.selected, it.videos.size, keyCode)) }
            else -> return false
        }
        return true
    }

    private fun play(video: PhoneVideo) {
        val url = url ?: return
        if (playing?.isActive == true) return
        playing = scope.launch {
            _ui.update { it.copy(starting = video.id, error = null) }
            try {
                withContext(Dispatchers.IO) { clientFor(url).play(video.id) }
                delay(12_000) // the phone starts the video, which replaces this screen
                _ui.update { it.copy(starting = null) }
            } catch (e: java.io.IOException) {
                TvLog.log("browse", "Play failed: ${e.message}")
                _ui.update { it.copy(starting = null, error = e.message ?: "The phone couldn't play that video") }
            }
        }
    }

    private companion object {
        const val KEY_URL = "phone_url"
        const val KEY_NAME = "phone_name"
    }
}
