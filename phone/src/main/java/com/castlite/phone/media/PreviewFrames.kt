package com.castlite.phone.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.LruCache
import com.castlite.phone.diagnostics.Diag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Small pictures from a video on the phone, shown above the seek bar while dragging it.
 * One file is kept open and one picture is read at a time; pictures already read are kept.
 */
class PreviewFrames(context: Context) {
    private val app = context.applicationContext
    private val lock = Mutex()
    private var openId: String? = null
    private var retriever: MediaMetadataRetriever? = null
    private val cache = LruCache<String, Bitmap>(60)

    /** The picture nearest to [positionMs], or null (web links, songs, unreadable files). */
    suspend fun frame(media: CastMedia, positionMs: Long): Bitmap? {
        if (media.isRemote || media.kind != MediaKind.VIDEO) return null
        val at = snap(positionMs, media.durationMs)
        val key = "${media.id}@$at"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            lock.withLock {
                ensureActive() // the finger may have moved on while we waited
                try {
                    val r = open(media) ?: return@withLock null
                    val option = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        r.getScaledFrameAtTime(at * 1_000, option, WIDTH, WIDTH)
                    } else {
                        r.getFrameAtTime(at * 1_000, option)?.let { full ->
                            Bitmap.createScaledBitmap(full, WIDTH, (WIDTH * full.height / full.width).coerceAtLeast(1), true)
                        }
                    }
                    bitmap?.also { cache.put(key, it) }
                } catch (e: Exception) {
                    Diag.log("preview", "No preview for ${media.displayName}: ${e.message}")
                    null
                }
            }
        }
    }

    /** Closes the file (the player screen was left). */
    suspend fun close() = withContext(Dispatchers.IO) { lock.withLock { closeLocked() } }

    private fun open(media: CastMedia): MediaMetadataRetriever? {
        if (openId == media.id) return retriever
        closeLocked()
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(app, media.uri)
            retriever = r
            openId = media.id
            r
        } catch (e: Exception) {
            runCatching { r.release() }
            null
        }
    }

    private fun closeLocked() {
        retriever?.let { runCatching { it.release() } }
        retriever = null
        openId = null
    }

    companion object {
        private const val WIDTH = 320

        /** Rounds to about 1/150 of the video (at least 2 s), so small finger moves reuse a picture. */
        fun snap(positionMs: Long, durationMs: Long): Long {
            val step = (durationMs / 150).coerceAtLeast(2_000)
            return positionMs.coerceAtLeast(0) / step * step
        }
    }
}
