package com.castlite.tv.browse

import android.content.Context
import android.view.KeyEvent
import androidx.media3.test.utils.robolectric.RobolectricUtil
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.castlite.protocol.PhoneBrowseClient
import com.castlite.protocol.PhoneVideo
import com.castlite.protocol.PhoneVideos
import com.castlite.protocol.ReceiverProtocol
import com.castlite.protocol.WeatherNow
import com.castlite.protocol.WeatherPlace
import com.castlite.tv.ambient.AmbientStore
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

@RunWith(AndroidJUnit4::class)
class BrowseAndAmbientTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("t", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val played = Collections.synchronizedList(mutableListOf<String>())
    private var videos = (1L..10L).map { PhoneVideo(it, "Video $it", if (it <= 7) "Camera" else "Download", 60_000, if (it == 9L) 20_000 else 0) }
    private lateinit var phone: NanoHTTPD
    private val url get() = "http://127.0.0.1:${phone.listeningPort}/tv/abc"

    @Before fun setUp() {
        phone = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response = when {
                session.uri.endsWith("/hello") -> newFixedLengthResponse("Pixel")
                session.uri.endsWith("/videos") -> newFixedLengthResponse(ReceiverProtocol.json.encodeToString(PhoneVideos.serializer(), PhoneVideos("Pixel", videos)))
                else -> { played += session.uri; newFixedLengthResponse("OK") }
            }
        }.apply { start(5_000, true) }
    }

    @After fun tearDown() { scope.cancel(); phone.stop() }

    @Test fun pickAVideoWithTheRemote() {
        val b = PhoneBrowser(prefs, scope)
        assertNull(b.ui.value.phone)
        b.link("Pixel", url)
        b.open()
        RobolectricUtil.runMainLooperUntil { b.ui.value.all.size == 10 }
        assertEquals(listOf(BrowseTabs.CONTINUE, BrowseTabs.ALL, "Camera", "Download"), b.ui.value.tabs)
        assertEquals("starts with what was being watched", listOf(9L), b.ui.value.videos.map { it.id })

        b.handleKey(KeyEvent.KEYCODE_DPAD_UP) // to the tabs
        repeat(3) { b.handleKey(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals(listOf(8L, 9L, 10L), b.ui.value.videos.map { it.id })
        b.handleKey(KeyEvent.KEYCODE_DPAD_DOWN)
        b.handleKey(KeyEvent.KEYCODE_DPAD_RIGHT)
        b.handleKey(KeyEvent.KEYCODE_DPAD_CENTER)
        RobolectricUtil.runMainLooperUntil { played.isNotEmpty() }
        assertEquals(listOf("/tv/abc/play/9"), played)

        videos = videos.filterNot { it.id == 8L } // deleted on the phone meanwhile
        b.refresh()
        RobolectricUtil.runMainLooperUntil { b.ui.value.all.size == 9 }
        assertEquals("stays on the same video", 9L, b.ui.value.videos[b.ui.value.selected].id)
        assertTrue(b.handleKey(KeyEvent.KEYCODE_BACK))
        assertFalse(b.ui.value.open)
        assertEquals("the link survives a restart", "Pixel", PhoneBrowser(prefs, scope).ui.value.phone)
        b.link("Pixel", null)
        assertNull(PhoneBrowser(prefs, scope).ui.value.phone)
    }

    @Test fun aPhoneThatIsGoneSaysSo() {
        val b = PhoneBrowser(prefs, scope) { PhoneBrowseClient("http://127.0.0.1:1/tv/x") }
        b.link("Pixel", url)
        b.check()
        RobolectricUtil.runMainLooperUntil { !b.ui.value.reachable }
        b.open()
        RobolectricUtil.runMainLooperUntil { b.ui.value.error != null }
        assertTrue(b.ui.value.error!!.contains("Pixel"))
    }

    @Test fun movingInTheGrid() {
        val right = KeyEvent.KEYCODE_DPAD_RIGHT; val left = KeyEvent.KEYCODE_DPAD_LEFT
        val up = KeyEvent.KEYCODE_DPAD_UP; val down = KeyEvent.KEYCODE_DPAD_DOWN
        // 10 videos: rows 0-3, 4-7, 8-9
        assertEquals(1, BrowseGrid.move(0, 10, right))
        assertEquals("the row ends", 3, BrowseGrid.move(3, 10, right))
        assertEquals(4, BrowseGrid.move(4, 10, left))
        assertEquals("a shorter last row: its last video", 9, BrowseGrid.move(7, 10, down))
        assertEquals(9, BrowseGrid.move(9, 10, down))
        assertEquals(-1, BrowseGrid.move(2, 10, up))
        assertEquals(0, BrowseGrid.move(-1, 10, down))
        assertEquals(-1, BrowseGrid.move(0, 0, down))
    }

    @Test fun photosAreStoredOnTheTv() {
        val dir = File(context.filesDir, "a")
        val store = AmbientStore(dir, prefs, maxPhotos = 2)
        fun jpeg(b: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), b.toByte(), 0)
        store.add(jpeg(1)); store.add(jpeg(2))
        assertTrue(runCatching { store.add(jpeg(3)) }.exceptionOrNull()!!.message!!.contains("holds 2 photos"))
        assertEquals(listOf(1, 2), AmbientStore(dir, prefs).photos.value.map { it.readBytes()[2].toInt() })
        assertEquals(0, store.clear().photos)
        assertTrue("not a photo", runCatching { store.add("GIF89a".toByteArray()) }.isFailure)
    }

    @Test fun weatherFollowsTheTown() {
        val store = AmbientStore(File(context.filesDir, "b"), prefs)
        val job = store.watchWeather(scope) { WeatherNow(it.latitude.toInt(), false, "☀", "Clear") }
        store.setPlace(WeatherPlace("Lahore", 31.0, 74.0))
        RobolectricUtil.runMainLooperUntil { store.weather.value?.temperature == 31 }
        assertEquals("Lahore", AmbientStore(File(context.filesDir, "b"), prefs).info().weather?.name)
        store.setPlace(null)
        assertNull(store.weather.value)
        job.cancel()
    }
}
