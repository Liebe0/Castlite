package com.castlite.phone.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.castlite.phone.diagnostics.Diag

/** A video, photo or song stored on the phone, as Android's media index lists it. */
data class LibraryItem(
    /** MediaStore row id; unique within its [kind]. */
    val id: Long,
    val uri: String,
    val name: String,
    /** "Camera", "Download", an album… */
    val folder: String,
    val kind: MediaKind,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val modifiedMs: Long,
) {
    val key: String get() = "${kind.name}-$id"
}

/** How much of the phone's media the user lets CastLite see. */
enum class LibraryAccess { ALL, SELECTED, NONE }

/** Reads the phone's videos, photos and songs. Blocking: call from Dispatchers.IO. */
class PhoneLibrary(context: Context) {
    private val app = context.applicationContext

    fun access(kind: MediaKind): LibraryAccess = when {
        granted(permissionFor(kind)) -> LibraryAccess.ALL
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && kind != MediaKind.AUDIO &&
            granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> LibraryAccess.SELECTED
        else -> LibraryAccess.NONE
    }

    /** Newest first. Empty without permission. */
    fun list(kind: MediaKind, limit: Int = 5_000): List<LibraryItem> {
        if (access(kind) == LibraryAccess.NONE) return emptyList()
        val folderColumn = if (kind == MediaKind.AUDIO) MediaStore.Audio.AudioColumns.ALBUM else "bucket_display_name"
        val columns = listOfNotNull(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED, folderColumn,
            "duration".takeIf { kind != MediaKind.IMAGE },
        )
        val collection = collectionFor(kind)
        val items = mutableListOf<LibraryItem>()
        try {
            app.contentResolver.query(collection, columns.toTypedArray(), null, null, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { c ->
                while (c.moveToNext() && items.size < limit) {
                    val size = c.getLong(3)
                    if (size <= 0) continue // still being written, or broken
                    val id = c.getLong(0)
                    items += LibraryItem(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        name = c.getString(1) ?: "Untitled",
                        folder = c.getString(5)?.takeIf { it.isNotBlank() } ?: "Other",
                        kind = kind,
                        mimeType = c.getString(2).orEmpty(),
                        sizeBytes = size,
                        durationMs = if (kind == MediaKind.IMAGE) 0 else c.getLong(6),
                        modifiedMs = c.getLong(4) * 1_000,
                    )
                }
            }
        } catch (e: Exception) {
            Diag.log("library", "Couldn't list $kind: ${e.message}")
        }
        return items
    }

    fun find(kind: MediaKind, id: Long): LibraryItem? = list(kind).firstOrNull { it.id == id }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        fun permissionFor(kind: MediaKind): String = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> Manifest.permission.READ_EXTERNAL_STORAGE
            kind == MediaKind.AUDIO -> Manifest.permission.READ_MEDIA_AUDIO
            kind == MediaKind.IMAGE -> Manifest.permission.READ_MEDIA_IMAGES
            else -> Manifest.permission.READ_MEDIA_VIDEO
        }

        /** Everything to ask for at once, so there is one dialog instead of three. */
        fun permissionsToAsk(): Array<String> = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_AUDIO)
            else -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
        }

        private fun collectionFor(kind: MediaKind): Uri = when (kind) {
            MediaKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            MediaKind.IMAGE -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
    }
}

/** Folder chips and search of the library screen (pure logic, unit-tested). */
object LibraryFilter {
    data class Folder(val name: String, val count: Int)

    /** Folders with the most files first. */
    fun folders(items: List<LibraryItem>): List<Folder> =
        items.groupingBy { it.folder }.eachCount().map { Folder(it.key, it.value) }.sortedWith(compareByDescending<Folder> { it.count }.thenBy { it.name.lowercase() })

    /** [folder] null = all. Every word of [query] must appear in the name or folder. */
    fun apply(items: List<LibraryItem>, folder: String?, query: String): List<LibraryItem> {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return items.filter { i ->
            (folder == null || i.folder == folder) && words.all { w -> i.name.lowercase().contains(w) || i.folder.lowercase().contains(w) }
        }
    }
}
