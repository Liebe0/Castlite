package com.castlite.phone.data

import com.castlite.phone.media.CastMedia
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** A saved queue. */
@Serializable
data class Playlist(val id: String, val name: String, val items: List<CastMedia>)

/** A video or long song that was stopped part-way. */
@Serializable
data class WatchEntry(val media: CastMedia, val positionMs: Long, val durationMs: Long, val updatedAtMs: Long) {
    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** A list kept in a small JSON file. Broken or missing files simply start empty. */
open class SavedList<T>(serializer: KSerializer<T>) {
    private val json = Json { ignoreUnknownKeys = true }
    private val listSerializer = ListSerializer(serializer)
    private val _items = MutableStateFlow<List<T>>(emptyList())
    val items: StateFlow<List<T>> = _items.asStateFlow()
    private var file: File? = null

    @Synchronized
    fun init(file: File) {
        this.file = file
        _items.value = runCatching { json.decodeFromString(listSerializer, file.readText()) }.getOrDefault(emptyList())
    }

    @Synchronized
    protected fun change(transform: (List<T>) -> List<T>) {
        val next = transform(_items.value)
        if (next == _items.value) return
        _items.value = next
        val target = file ?: return
        runCatching {
            // Write next to it, then swap: a crash can't leave half a file.
            val tmp = File(target.path + ".tmp")
            tmp.writeText(json.encodeToString(listSerializer, next))
            if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        }
    }
}

/** Saved playlists, in the order they were made. */
object Playlists : SavedList<Playlist>(Playlist.serializer()) {

    /** Saves [items] as [name]; an existing playlist with that name is replaced. */
    fun save(name: String, items: List<CastMedia>) {
        val clean = name.trim().ifEmpty { "Playlist ${this.items.value.size + 1}" }
        change { all ->
            val old = all.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            if (old != null) all.map { if (it.id == old.id) it.copy(items = items) else it }
            else all + Playlist(UUID.randomUUID().toString(), clean, items)
        }
    }

    fun delete(id: String) = change { all -> all.filterNot { it.id == id } }
}

/** "Continue watching": what was stopped part-way, most recent first. */
object WatchHistory : SavedList<WatchEntry>(WatchEntry.serializer()) {
    private const val MAX = 12

    fun update(media: CastMedia, positionMs: Long, durationMs: Long, nowMs: Long) = change { all ->
        (listOf(WatchEntry(media, positionMs, durationMs, nowMs)) + all.filterNot { it.media.contentUri == media.contentUri }).take(MAX)
    }

    fun remove(contentUri: String) = change { all -> all.filterNot { it.media.contentUri == contentUri } }
}
