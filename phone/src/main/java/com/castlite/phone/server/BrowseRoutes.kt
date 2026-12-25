package com.castlite.phone.server

import com.castlite.protocol.PhoneVideo
import com.castlite.protocol.PhoneVideos
import com.castlite.protocol.ReceiverProtocol
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import java.io.IOException
import java.security.MessageDigest

/** What a linked TV may see of this phone (see PhoneBrowse.kt in the protocol module). */
interface BrowseSource {
    /** The secret part of the address; null while browsing is switched off. */
    val token: String?
    val phoneName: String
    fun videos(): List<PhoneVideo>
    fun thumbnail(id: Long): ByteArray?

    /** Casts the video to the TV at [tvIp]. Throws [IOException] with a readable message. */
    fun play(id: Long, tvIp: String)
}

/** `/tv/<token>/…`: the phone's video list for the TV's remote. */
class BrowseRoutes(private val source: BrowseSource) {

    fun serve(session: IHTTPSession): Response {
        val parts = session.uri.removePrefix("/tv/").split('/')
        val token = source.token
        if (token == null || !MessageDigest.isEqual(parts[0].toByteArray(), token.toByteArray())) return text(Response.Status.NOT_FOUND, "Not found")
        val id = parts.getOrNull(2)?.toLongOrNull()
        return when {
            parts.getOrNull(1) == "hello" && session.method == Method.GET -> text(Response.Status.OK, source.phoneName)
            parts.getOrNull(1) == "videos" && session.method == Method.GET -> {
                val json = ReceiverProtocol.json.encodeToString(PhoneVideos.serializer(), PhoneVideos(source.phoneName, source.videos()))
                val bytes = json.toByteArray(Charsets.UTF_8)
                NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", bytes.inputStream(), bytes.size.toLong())
            }
            parts.getOrNull(1) == "thumb" && id != null && session.method == Method.GET -> {
                val jpeg = source.thumbnail(id) ?: return text(Response.Status.NOT_FOUND, "No picture")
                NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "image/jpeg", jpeg.inputStream(), jpeg.size.toLong()).also { it.addHeader("Cache-Control", "max-age=86400") }
            }
            parts.getOrNull(1) == "play" && id != null && session.method == Method.POST -> try {
                source.play(id, session.remoteIpAddress.orEmpty())
                text(Response.Status.OK, "OK")
            } catch (e: IOException) {
                text(Response.Status.CONFLICT, e.message ?: "The phone couldn't play that video")
            }
            else -> text(Response.Status.NOT_FOUND, "Not found")
        }
    }

    private fun text(status: Response.Status, message: String): Response = NanoHTTPD.newFixedLengthResponse(status, "text/plain; charset=utf-8", message)
}
