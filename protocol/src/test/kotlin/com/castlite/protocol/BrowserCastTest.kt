package com.castlite.protocol

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.random.Random

/** The TV's server with a pretend browser that answers its requests for pieces of a file. */
class BrowserCastTest {

    /** Remembers the queue and pretends to play it. */
    private class FakeTv : ReceiverHandler {
        @Volatile var status = ReceiverStatus()
        @Volatile var loaded: List<QueueItem> = emptyList()
        val photos = mutableListOf<ByteArray>()
        override fun info() = ReceiverInfo("Test TV", "Model", "1.2")
        override fun status() = status
        override fun handle(command: Command, client: String): ReceiverStatus {
            status = when (command) {
                is Command.Load -> { loaded = command.items; ReceiverStatus(ReceiverState.PLAYING, command.startIndex, command.items.size, 0, 60_000, 50, command.items[command.startIndex].title) }
                is Command.Seek -> status.copy(positionMs = command.positionMs)
                Command.Pause -> status.copy(state = ReceiverState.PAUSED)
                Command.Play -> status.copy(state = ReceiverState.PLAYING)
                is Command.JumpTo -> status.copy(index = command.index, title = loaded[command.index].title)
                Command.Stop -> ReceiverStatus()
                else -> status
            }
            return status
        }
        override fun ambient() = AmbientInfo(photos.size, 2)
        override fun addAmbientPhoto(jpeg: ByteArray): AmbientInfo { check(photos.size < 2) { "Full" }; photos += jpeg; return ambient() }
        override fun clearAmbientPhotos(): AmbientInfo { photos.clear(); return ambient() }
    }

    private val tv = FakeTv()
    private lateinit var server: ReceiverApiServer
    private val base get() = "http://127.0.0.1:${server.listeningPort}"
    private val movie = Random(5).nextBytes(9_000_000)
    @Volatile private var browserOpen = true
    @Volatile private var piecesSent = 0

    @Before fun setUp() {
        server = ReceiverApiServer(tv, 0).apply { start(5_000, true) }
    }

    @After fun tearDown() {
        browserOpen = false
        server.stop()
    }

    private fun http(path: String, method: String = "GET", body: ByteArray? = null, headers: Map<String, String> = emptyMap()): Pair<Int, ByteArray> {
        val c = (URL(if (path.startsWith("http")) path else base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            readTimeout = 30_000
            if (body != null) { doOutput = true; outputStream.use { it.write(body) } }
        }
        return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0))
    }

    /** Offers [movie] and keeps answering "next", like the page does. Returns its URL for the player. */
    private fun openPage(page: String = "page1", feeders: Int = 3): String {
        val (code, reply) = http("/pc/open", "POST", """{"page":"$page","files":[{"name":"My film (1).mkv","type":"video/x-matroska","size":${movie.size}}]}""".toByteArray())
        assertEquals(200, code)
        repeat(feeders) {
            thread(isDaemon = true) {
                while (browserOpen) {
                    val (status, json) = runCatching { http("/pc/next?page=$page") }.getOrNull() ?: break
                    if (status == 410) break
                    if (status != 200) continue
                    val p = ReceiverProtocol.json.decodeFromString(BrowserCast.Piece.serializer(), String(json))
                    http("/pc/data?request=${p.request}", "POST", movie.copyOfRange(p.start.toInt(), p.end.toInt() + 1))
                    piecesSent++
                }
            }
        }
        return ReceiverProtocol.json.decodeFromString(BrowserCast.Opened.serializer(), String(reply)).urls.single()
    }

    @Test fun thePlayerReadsTheWholeFileThroughThePage() {
        val url = openPage()
        assertTrue(url, url.endsWith("/My_film_1_.mkv"))
        val (code, bytes) = http(url)
        assertEquals(200, code)
        assertArrayEquals(movie, bytes)
    }

    @Test fun skippingOnlyFetchesWhatIsNeeded() {
        val url = openPage()
        val (code, bytes) = http(url, headers = mapOf("Range" to "bytes=8500000-"))
        assertEquals(206, code)
        assertArrayEquals(movie.copyOfRange(8_500_000, movie.size), bytes)
        assertTrue("sent $piecesSent pieces", piecesSent <= 3)
        assertEquals(416, http(url, headers = mapOf("Range" to "bytes=${movie.size}-")).first)
    }

    @Test fun abandonedReadsDontBlockTheNextOne() {
        val url = openPage()
        repeat(5) { i -> // the player opens, reads a little and jumps, again and again
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("Range", "bytes=${i * 1_000_000}-")
            c.inputStream.read(ByteArray(1_000))
            c.disconnect()
        }
        assertArrayEquals(movie.copyOfRange(7_000_000, movie.size), http(url, headers = mapOf("Range" to "bytes=7000000-")).second)
    }

    /** Browsers ask for compressed replies; an empty reply must stay empty or the connection breaks. */
    @Test fun emptyRepliesAreReallyEmpty() {
        java.net.Socket("127.0.0.1", server.listeningPort).use { s ->
            s.soTimeout = 3_000
            openPage("p", feeders = 0)
            repeat(2) { // the second reply on the same connection must start cleanly
                s.getOutputStream().write("POST /pc/data?request=999 HTTP/1.1\r\nHost: x\r\nAccept-Encoding: gzip\r\nContent-Length: 1\r\n\r\nx".toByteArray())
                val head = StringBuilder()
                while (!head.endsWith("\r\n\r\n")) head.append(s.getInputStream().read().toChar())
                assertTrue(head.toString(), head.startsWith("HTTP/1.1 204"))
            }
        }
    }

    @Test fun aNewPageTakesOver() {
        openPage("old", feeders = 0)
        openPage("new", feeders = 1)
        assertEquals(410, http("/pc/next?page=old").first)
    }

    @Test fun otherWebsitesCantControlTheTv() {
        val own = "http://127.0.0.1:${server.listeningPort}"
        assertEquals(403, postFrom("https://example.com", "/api/command"))
        assertEquals(403, postFrom("http://192.168.1.5:80", "/pc/open"))
        assertEquals("our own page", 200, postFrom(own, "/api/command"))
        assertEquals("the phone sends no Origin", 200, postFrom(null, "/api/command"))
    }

    /** A raw request, because Java's HTTP client refuses to send an Origin header. */
    private fun postFrom(origin: String?, path: String): Int = java.net.Socket("127.0.0.1", server.listeningPort).use { s ->
        val body = """{"action":"stop"}"""
        s.getOutputStream().write(
            ("POST $path HTTP/1.1\r\nHost: 127.0.0.1:${server.listeningPort}\r\n" + (origin?.let { "Origin: $it\r\n" } ?: "") +
                "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body").toByteArray(),
        )
        s.getInputStream().bufferedReader().readLine().split(' ')[1].toInt()
    }

    @Test fun waitingScreenPhotos() {
        val client = ReceiverClient("127.0.0.1", server.listeningPort)
        assertEquals(1, client.addAmbientPhoto(byteArrayOf(1, 2, 3)).photos)
        assertArrayEquals(byteArrayOf(1, 2, 3), tv.photos.single())
        client.addAmbientPhoto(byteArrayOf(4))
        val full = runCatching { client.addAmbientPhoto(byteArrayOf(5)) }.exceptionOrNull()
        assertEquals("Full", (full as IOException).message)
        assertEquals(0, client.clearAmbientPhotos().photos)
    }

    /** Not a test by itself: serves the page for a real browser (PC_HOLD=<file> writes the port there). */
    @Test fun holdForARealBrowser() {
        val hold = System.getenv("PC_HOLD")
        assumeTrue(hold != null)
        File(hold!!).writeText(server.listeningPort.toString())
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end && File(hold).exists()) Thread.sleep(200)
    }
}
