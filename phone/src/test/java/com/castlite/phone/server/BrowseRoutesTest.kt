package com.castlite.phone.server

import com.castlite.protocol.PhoneBrowseClient
import com.castlite.protocol.PhoneVideo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The TV's client against the phone's real media server. */
class BrowseRoutesTest {
    private val played = mutableListOf<Pair<Long, String>>()
    private val source = object : BrowseSource {
        override var token: String? = "secret123"
        override val phoneName = "Anna's phone"
        override fun videos() = listOf(PhoneVideo(7, "Urlaub – میری فلم.mp4", "Camera", 60_000, 30_000))
        override fun thumbnail(id: Long) = if (id == 7L) byteArrayOf(1, 2, 3) else null
        override fun play(id: Long, tvIp: String) { if (id != 7L) throw IOException("That video is no longer on the phone"); played += id to tvIp }
    }
    private lateinit var server: MediaHttpServer
    private val base get() = "http://127.0.0.1:${server.listeningPort}/tv"

    @Before fun setUp() { server = MediaHttpServer({ _, _ -> null }, 0, browse = source).apply { start(5_000, true) } }
    @After fun tearDown() = server.stop()

    @Test fun theTvListsAndPlaysVideos() {
        val before = ServerMonitor.requests.value.size
        val tv = PhoneBrowseClient("$base/secret123")
        assertTrue(tv.isThere())
        assertEquals("Anna's phone", tv.videos().phone)
        assertEquals(source.videos(), tv.videos().videos)
        assertEquals(3, URL(tv.thumbUrl(7)).readBytes().size)
        tv.play(7)
        assertEquals(listOf(7L to "127.0.0.1"), played)
        assertEquals("That video is no longer on the phone", runCatching { tv.play(8) }.exceptionOrNull()?.message)
        assertEquals("the TV's questions must not keep the phone awake", before, ServerMonitor.requests.value.size)
    }

    @Test fun onlyWithTheRightAddressAndWhileSwitchedOn() {
        assertFalse(PhoneBrowseClient("$base/guess").isThere())
        assertEquals(404, (URL("$base/").openConnection() as HttpURLConnection).responseCode)
        source.token = null
        assertFalse(PhoneBrowseClient("$base/secret123").isThere())
        assertFalse(PhoneBrowseClient("$base/null").isThere())
    }
}
