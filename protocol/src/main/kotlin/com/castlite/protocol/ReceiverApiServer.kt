package com.castlite.protocol

import fi.iki.elonen.NanoHTTPD
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.logging.Level
import java.util.logging.Logger

/**
 * What the TV app implements. Calls arrive on server worker threads; implementations
 * must hop to their own thread (the TV app posts to the main thread for ExoPlayer).
 */
interface ReceiverHandler {
    fun info(): ReceiverInfo
    fun status(): ReceiverStatus

    /**
     * Executes [command] and returns the new status.
     * @param client IP address of the phone that sent it (shown on the TV).
     * @throws IllegalArgumentException / IllegalStateException with a readable message.
     */
    fun handle(command: Command, client: String): ReceiverStatus

    /** Plain-text diagnostics (device info, capabilities, recent log). */
    fun diagnostics(): String = ""

    /** The waiting screen's photos and weather; null if this TV app has none. */
    fun ambient(): AmbientInfo? = null

    /** Adds a photo to the waiting screen. Throws [IllegalStateException] when it's full. */
    fun addAmbientPhoto(jpeg: ByteArray): AmbientInfo = throw IllegalStateException("Not supported")
    fun clearAmbientPhotos(): AmbientInfo = throw IllegalStateException("Not supported")
}

/** HTTP server for the receiver API (see [ReceiverProtocol]). Runs inside the TV app. */
class ReceiverApiServer(
    private val handler: ReceiverHandler,
    port: Int = ReceiverProtocol.PORT,
    private val browser: BrowserCast = BrowserCast(),
) : NanoHTTPD(port) {

    init {
        Logger.getLogger(NanoHTTPD::class.java.name).level = Level.OFF
    }

    /**
     * NanoHTTPD compresses text for browsers, but it does so for empty replies (204) too, and
     * those extra bytes corrupt the next reply on the connection. Nothing here needs it.
     */
    override fun useGzipWhenAccepted(r: Response): Boolean = false

    override fun serve(session: IHTTPSession): Response {
        val response = try {
            when {
                isForeign(session) -> result(Response.Status.FORBIDDEN, CommandResult(false, "Not allowed from another website"))
                session.uri.startsWith("/pc/") -> browserCast(session)
                session.method == Method.GET && session.uri == "/" -> page()
                session.uri == ReceiverProtocol.PATH_AMBIENT -> ambient(session)
                session.method == Method.GET && session.uri == ReceiverProtocol.PATH_INFO ->
                    ok(ReceiverProtocol.json.encodeToString(ReceiverInfo.serializer(), handler.info()))
                session.method == Method.GET && session.uri == ReceiverProtocol.PATH_STATUS ->
                    ok(ReceiverProtocol.json.encodeToString(ReceiverStatus.serializer(), handler.status()))
                session.method == Method.POST && session.uri == ReceiverProtocol.PATH_COMMAND -> command(session)
                session.method == Method.GET && session.uri == ReceiverProtocol.PATH_DIAGNOSTICS ->
                    newFixedLengthResponse(Response.Status.OK, "text/plain; charset=utf-8", handler.diagnostics())
                else -> result(Response.Status.NOT_FOUND, CommandResult(false, "Unknown endpoint ${session.method} ${session.uri}"))
            }
        } catch (e: Exception) {
            result(Response.Status.INTERNAL_ERROR, CommandResult(false, e.message ?: e.javaClass.simpleName))
        }
        response.addHeader("Cache-Control", "no-store")
        return response
    }

    /**
     * Browsers name the website a request comes from. Only our own page may talk to the TV;
     * otherwise any site opened on a computer at home could. (Phones don't send this.)
     */
    private fun isForeign(session: IHTTPSession): Boolean {
        val origin = session.headers["origin"] ?: return false
        return origin.substringAfter("://") != session.headers["host"]
    }

    // ---- Casting from a computer (see BrowserCast) ------------------------------------------

    private fun page(): Response {
        val html = ReceiverApiServer::class.java.getResourceAsStream("/castlite-pc.html")?.use { it.readBytes() }
            ?: return text(Response.Status.NOT_FOUND, "CastLite TV")
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html.inputStream(), html.size.toLong())
    }

    private fun browserCast(session: IHTTPSession): Response {
        val query = session.parameters
        fun param(name: String) = query[name]?.firstOrNull() ?: throw IllegalArgumentException("Missing $name")
        return try {
            when {
                session.method == Method.POST && session.uri == "/pc/open" -> {
                    val open = ReceiverProtocol.json.decodeFromString(BrowserCast.Open.serializer(), readBody(session))
                    val ids = browser.open(open)
                    val urls = ids.mapIndexed { i, id -> "http://127.0.0.1:$listeningPort/pc/media/$id/${urlName(open.files[i].name)}" }
                    ok(ReceiverProtocol.json.encodeToString(BrowserCast.Opened.serializer(), BrowserCast.Opened(urls)))
                }
                session.method == Method.GET && session.uri == "/pc/next" ->
                    browser.next(param("page"), LONG_POLL_MS)?.let { ok(ReceiverProtocol.json.encodeToString(BrowserCast.Piece.serializer(), it)) }
                        ?: json(Response.Status.NO_CONTENT, "")
                session.method == Method.POST && session.uri == "/pc/data" -> {
                    val length = session.headers["content-length"]?.toIntOrNull() ?: 0
                    require(length in 1..BrowserCast.MAX_PIECE) { "Bad size" }
                    browser.deliver(param("request").toLong(), length, session.inputStream)
                    json(Response.Status.NO_CONTENT, "")
                }
                session.method == Method.GET && session.uri.startsWith("/pc/media/") -> browserMedia(session)
                else -> text(Response.Status.NOT_FOUND, "Not found")
            }
        } catch (e: BrowserCast.GoneException) {
            text(Response.Status.lookup(410), e.message.orEmpty())
        } catch (e: IllegalArgumentException) {
            text(Response.Status.BAD_REQUEST, e.message.orEmpty())
        }
    }

    /** What the TV's own player reads; nobody else gets the computer's files. */
    private fun browserMedia(session: IHTTPSession): Response {
        if (session.remoteIpAddress != "127.0.0.1") return text(Response.Status.FORBIDDEN, "Only for this TV")
        val id = session.uri.removePrefix("/pc/media/").substringBefore('/')
        val file = browser.file(id) ?: return text(Response.Status.NOT_FOUND, "That file is no longer offered")
        val total = file.info.size
        val start = session.headers["range"]?.let { Regex("bytes=(\\d+)-").find(it)?.groupValues?.get(1)?.toLongOrNull() }
        if (start != null && start >= total) {
            return text(Response.Status.RANGE_NOT_SATISFIABLE, "Past the end").also { it.addHeader("Content-Range", "bytes */$total") }
        }
        val type = file.info.type.ifEmpty { "application/octet-stream" }
        val from = start ?: 0
        val status = if (start == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
        return newFixedLengthResponse(status, type, browser.read(id, from), total - from).also {
            it.addHeader("Accept-Ranges", "bytes")
            if (start != null) it.addHeader("Content-Range", "bytes $from-${total - 1}/$total")
        }
    }

    /** Keeps the ending (players look at it) and drops everything a URL can't hold. */
    private fun urlName(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]+"), "_").takeLast(80).ifEmpty { "file" }

    // ---- Waiting screen ------------------------------------------------------------------------

    private fun ambient(session: IHTTPSession): Response {
        val info = when (session.method) {
            Method.GET -> handler.ambient()
            Method.POST -> {
                val length = session.headers["content-length"]?.toIntOrNull() ?: 0
                if (length !in 1..MAX_PHOTO) return result(Response.Status.BAD_REQUEST, CommandResult(false, "Photo too large"))
                val jpeg = BrowserCast.readExactly(session.inputStream, length)
                try {
                    handler.addAmbientPhoto(jpeg)
                } catch (e: IllegalStateException) {
                    return result(Response.Status.CONFLICT, CommandResult(false, e.message))
                }
            }
            Method.DELETE -> handler.clearAmbientPhotos()
            else -> null
        } ?: return result(Response.Status.NOT_FOUND, CommandResult(false, "Not supported"))
        return ok(ReceiverProtocol.json.encodeToString(AmbientInfo.serializer(), info))
    }

    private fun text(status: Response.Status, message: String): Response = newFixedLengthResponse(status, "text/plain; charset=utf-8", message)

    private fun command(session: IHTTPSession): Response {
        val body = readBody(session)
        val command = try {
            ReceiverProtocol.json.decodeFromString(Command.serializer(), body)
        } catch (e: SerializationException) {
            return result(Response.Status.BAD_REQUEST, CommandResult(false, "Invalid command: ${e.message}"))
        } catch (e: IllegalArgumentException) {
            return result(Response.Status.BAD_REQUEST, CommandResult(false, "Invalid command: ${e.message}"))
        }
        return try {
            val status = handler.handle(command, session.remoteIpAddress ?: "")
            result(Response.Status.OK, CommandResult(true, status = status))
        } catch (e: IllegalArgumentException) {
            result(Response.Status.BAD_REQUEST, CommandResult(false, e.message))
        } catch (e: IllegalStateException) {
            result(Response.Status.CONFLICT, CommandResult(false, e.message))
        }
    }

    /**
     * Reads the request body as UTF-8. (NanoHTTPD's parseBody() decodes JSON as
     * US-ASCII, which would mangle non-English file names.)
     */
    private fun readBody(session: IHTTPSession): String {
        val length = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (length <= 0) return ""
        require(length <= MAX_BODY) { "Command too large" }
        val buffer = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = session.inputStream.read(buffer, read, length - read)
            if (n < 0) throw IOException("Body ended early")
            read += n
        }
        return String(buffer, Charsets.UTF_8)
    }

    private fun ok(body: String) = json(Response.Status.OK, body)

    private fun result(status: Response.Status, result: CommandResult) =
        json(status, ReceiverProtocol.json.encodeToString(CommandResult.serializer(), result))

    private fun json(status: Response.Status, body: String): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", body)

    private companion object {
        const val MAX_BODY = 1_000_000 // a queue of a few thousand items
        const val MAX_PHOTO = 6 * 1024 * 1024
        const val LONG_POLL_MS = 15_000L
    }
}
