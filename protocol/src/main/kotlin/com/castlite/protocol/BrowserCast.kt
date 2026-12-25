package com.castlite.protocol

import kotlinx.serialization.Serializable
import java.io.IOException
import java.io.InputStream
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/**
 * Casting from a computer without installing anything: the TV serves a small web page, and
 * the browser offers the files dropped on it. Files are not copied to the TV. The player
 * reads `http://127.0.0.1:8766/pc/media/<id>/<name>`, and each piece it needs is asked for
 * and sent by the page:
 *
 * ```
 * page ── POST /pc/open  {page, files} ──►  ids
 * page ── GET  /pc/next?page=…         ──►  (waits)  "bytes 4194304–6291455 of file 2"
 * page ── POST /pc/data?request=…      ──►  those bytes ──► player
 * ```
 *
 * So a 20 GB movie needs no space on the TV, skipping works, and a TV on another router
 * works too, since the computer opens every connection. The page has to stay open.
 */
class BrowserCast(private val log: (String) -> Unit = {}) {

    @Serializable
    data class FileInfo(val name: String, val type: String = "", val size: Long)

    @Serializable
    data class Open(val page: String, val files: List<FileInfo>)

    @Serializable
    data class Opened(val urls: List<String>)

    /** "Send me these bytes" ([end] inclusive). */
    @Serializable
    data class Piece(val request: Long, val file: Int, val start: Long, val end: Long)

    private class Pending(val piece: Piece, val page: String) {
        val bytes = CompletableFuture<ByteArray>()
        @Volatile var attempts = 0
        @Volatile var askedAtMs = 0L
    }

    class File(val page: String, val index: Int, val info: FileInfo)

    private val files = ConcurrentHashMap<String, File>()
    private val queue = LinkedBlockingDeque<Pending>()
    private val inFlight = ConcurrentHashMap<Long, Pending>()
    private val nextRequest = AtomicLong(1)
    @Volatile private var page: String? = null
    @Volatile private var lastPollMs = 0L

    /** A page offers files; it replaces any other page's. Returns an id per file. */
    @Synchronized
    fun open(open: Open): List<String> {
        require(open.page.isNotBlank() && open.files.isNotEmpty()) { "No files" }
        require(open.files.all { it.size > 0 }) { "Empty file" }
        reset()
        page = open.page
        lastPollMs = System.currentTimeMillis()
        log("Computer offers ${open.files.size} file(s)")
        return open.files.mapIndexed { i, f ->
            TunnelProtocol.newToken().also { files[it] = File(open.page, i, f) }
        }
    }

    fun file(id: String): File? = files[id]

    /** The browser's long poll: the next piece to send, or null after [waitMs]. */
    fun next(page: String, waitMs: Long): Piece? {
        if (page != this.page) throw GoneException()
        lastPollMs = System.currentTimeMillis()
        askAgainForLostPieces()
        val deadline = System.currentTimeMillis() + waitMs
        while (true) {
            val pending = queue.pollFirst((deadline - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS) ?: return null
            if (pending.bytes.isDone) continue // skipped ahead meanwhile: nobody wants it any more
            if (page != this.page) throw GoneException()
            pending.askedAtMs = System.currentTimeMillis()
            inFlight[pending.piece.request] = pending
            return pending.piece
        }
    }

    /** Our question or the page's answer got lost (Wi-Fi hiccup): put it first in line again. */
    private fun askAgainForLostPieces() {
        val now = System.currentTimeMillis()
        for (p in inFlight.values) {
            if (now - p.askedAtMs > LOST_AFTER_MS && inFlight.remove(p.piece.request, p) && !p.bytes.isDone) queue.offerFirst(p)
        }
    }

    /** The browser sends a piece. A transfer that breaks off is asked for again. */
    fun deliver(request: Long, length: Int, body: InputStream) {
        val pending = inFlight.remove(request)
        val wanted = pending?.let { (it.piece.end - it.piece.start + 1).toInt() } ?: -1
        try {
            // Always read the body, even if nobody wants it: the connection is reused.
            val bytes = readExactly(body, length)
            if (pending == null) return
            if (length != wanted) throw IOException("Expected $wanted bytes, got $length")
            pending.bytes.complete(bytes)
        } catch (e: IOException) {
            if (pending != null) {
                if (++pending.attempts < 3) queue.offerFirst(pending) else pending.bytes.completeExceptionally(e)
            }
            throw e
        }
    }

    /** The bytes of file [id] from [start], fetched from the page while they're read. */
    fun read(id: String, start: Long): InputStream {
        val file = files[id] ?: throw IOException("That file is no longer offered")
        if (System.currentTimeMillis() - lastPollMs > PAGE_GONE_MS) throw IOException("The page on the computer was closed")
        return PieceStream(file, start)
    }

    @Synchronized
    fun reset() {
        page = null
        files.clear()
        (queue + inFlight.values).forEach { it.bytes.completeExceptionally(IOException("Replaced by another page")) }
        queue.clear()
        inFlight.clear()
    }

    /** Thrown to a page that another page has replaced. */
    class GoneException : IllegalStateException("Another page is casting now")

    /** Reads ahead a few pieces, so the player never waits for a round trip. */
    private inner class PieceStream(private val file: File, start: Long) : InputStream() {
        private val ahead = ArrayDeque<Pending>()
        private var askFrom = start
        private var current: ByteArray? = null
        private var at = 0
        private var closed = false

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (closed) throw IOException("Closed")
            var data = current
            if (data == null || at == data.size) {
                fill()
                val next = ahead.pollFirst() ?: return -1
                data = await(next)
                fill()
                current = data
                at = 0
            }
            val n = minOf(len, data.size - at)
            System.arraycopy(data, at, b, off, n)
            at += n
            return n
        }

        private fun fill() {
            while (ahead.size < READ_AHEAD && askFrom < file.info.size) {
                // Small first piece: a jump starts quickly.
                val size = if (ahead.isEmpty() && current == null) FIRST_PIECE else PIECE
                val end = minOf(askFrom + size, file.info.size) - 1
                val p = Pending(Piece(nextRequest.getAndIncrement(), file.index, askFrom, end), file.page)
                askFrom = end + 1
                ahead.addLast(p)
                queue.offerLast(p)
            }
        }

        private fun await(p: Pending): ByteArray = try {
            p.bytes.get(PIECE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            throw IOException("The computer stopped sending. Is the page still open?")
        } catch (e: ExecutionException) {
            throw IOException(e.cause?.message ?: "Transfer failed", e.cause)
        }

        override fun close() {
            closed = true
            // Whatever is still queued is skipped when its turn comes.
            ahead.forEach { it.bytes.cancel(false) }
            ahead.clear()
        }
    }

    companion object {
        const val PIECE = 2L * 1024 * 1024
        const val FIRST_PIECE = 256L * 1024
        const val READ_AHEAD = 3
        const val PIECE_TIMEOUT_MS = 20_000L
        const val LOST_AFTER_MS = 7_000L
        /** Pages poll all the time; one that has been silent this long is closed. */
        const val PAGE_GONE_MS = 45_000L
        /** Largest body /pc/data accepts. */
        const val MAX_PIECE = PIECE.toInt()

        internal fun readExactly(input: InputStream, length: Int): ByteArray {
            val out = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(out, read, length - read)
                if (n < 0) throw IOException("Transfer broke off after $read of $length bytes")
                read += n
            }
            return out
        }
    }
}
