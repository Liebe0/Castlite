package com.castlite.tv.playback

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import androidx.media3.common.Player
import androidx.media3.test.utils.robolectric.RobolectricUtil
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.castlite.protocol.Command
import com.castlite.protocol.MediaType
import com.castlite.protocol.QueueItem
import com.castlite.protocol.ReceiverState
import com.castlite.protocol.SubtitleStyle
import com.castlite.protocol.TrackKind
import com.castlite.protocol.TunnelClient
import com.castlite.protocol.TunnelServer
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileInputStream
import java.util.Collections

/**
 * The real [PlaybackEngine] (ExoPlayer, simulated decoders) streaming a real 2:30 video
 * over HTTP the way the phone serves it, and seeking from the phone and the remote.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackEngineSeekTest {

    @get:Rule val codecs: ShadowMediaCodecConfig = ShadowMediaCodecConfig.forAllSupportedMimeTypes()

    private val ranges: MutableList<String?> = Collections.synchronizedList(mutableListOf())
    private lateinit var http: NanoHTTPD
    private var tunnelServer: TunnelServer? = null
    private var tunnelClient: TunnelClient? = null
    private lateinit var engine: PlaybackEngine

    /** Like the phone's media server: 200 with a length, 206 for ranges. [slow] = Wi-Fi-like speed. */
    private fun serve(resource: String, slow: Boolean = false): String {
        // Gradle runs unit tests from the module directory.
        val file = File("src/test/resources/media/$resource").takeIf { it.isFile } ?: File("tv/src/test/resources/media/$resource")
        http = object : NanoHTTPD("127.0.0.1", 0) {
            override fun serve(session: IHTTPSession): Response {
                val total = file.length()
                val range = session.headers["range"]
                ranges += range
                val parts = range?.removePrefix("bytes=")?.split("-")
                val r = if (parts != null) {
                    val start = parts[0].toLong()
                    val end = parts.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toLong() ?: (total - 1)
                    newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, "video/mp4", body(FileInputStream(file).apply { skip(start) }, slow), end - start + 1)
                        .apply { addHeader("Content-Range", "bytes $start-$end/$total") }
                } else {
                    newFixedLengthResponse(Response.Status.OK, "video/mp4", body(FileInputStream(file), slow), total)
                }
                r.addHeader("Accept-Ranges", "bytes")
                return r
            }
        }.apply { start(5_000, true) }
        return "http://127.0.0.1:${http.listeningPort}/media/abc/$resource"
    }

    /** ~100 KB/s, so the player can't have the whole file buffered when it seeks. */
    private fun body(input: java.io.InputStream, slow: Boolean): java.io.InputStream = if (!slow) input else object : java.io.FilterInputStream(input) {
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            Thread.sleep(20)
            return super.read(b, off, minOf(len, 2_048))
        }
    }

    @After fun tearDown() {
        if (::engine.isInitialized) engine.player.release()
        tunnelClient?.close()
        tunnelServer?.close()
        http.stop()
    }

    private fun play(url: String) {
        engine = PlaybackEngine(ApplicationProvider.getApplicationContext<Context>(), CoroutineScope(Dispatchers.Main.immediate))
        engine.execute(Command.Load(listOf(QueueItem(url, "Test", "video/mp4", MediaType.VIDEO, 150_000))), "phone")
        RobolectricUtil.runMainLooperUntil { engine.player.playbackState == Player.STATE_READY }
    }

    private fun awaitReady() = RobolectricUtil.runMainLooperUntil { engine.player.playbackState == Player.STATE_READY }

    @Test fun phoneSeekBarAndRemoteMoveThePlayback() {
        play(serve("seek.mp4"))
        assertTrue(engine.player.isCurrentMediaItemSeekable)

        engine.execute(Command.Seek(80_000), "phone") // "put the video on 1:20"
        awaitReady()
        assertEquals(80_000, engine.player.currentPosition)
        assertEquals(80_000, engine.ui.value.positionMs)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("shown while the key is down", 90_000L, engine.ui.value.scrubMs)
        awaitPosition(90_000)

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        awaitPosition(80_000)
        assertNull(engine.ui.value.scrubMs)
    }

    @Test fun holdingTheKeyMakesOneBigJump() {
        play(serve("seek.mp4"))
        engine.pause()
        var t = SystemClock.uptimeMillis()
        val down = t
        repeat(40) { i -> engine.handleKey(KeyEvent(down, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, i)); t += 50 }
        val target = engine.ui.value.scrubMs!!
        assertTrue("held 2 s: $target", target > 90_000)
        assertEquals("the video waits for the release", 0L, engine.player.currentPosition)
        engine.handleKey(KeyEvent(down, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0))
        awaitPosition(target)
    }

    @Test fun backCancelsASkip() {
        play(serve("seek.mp4"))
        engine.pause()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(engine.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertNull(engine.ui.value.scrubMs)
        assertEquals(0L, engine.player.currentPosition)
        assertNotNull("still playing the video", engine.ui.value.item)
    }

    private fun press(keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        engine.handleKey(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        engine.handleKey(KeyEvent(now, now + 60, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun awaitPosition(ms: Long) = RobolectricUtil.runMainLooperUntil {
        engine.player.currentPosition in ms..ms + 1_500 && engine.player.playbackState == Player.STATE_READY
    }

    // ---- Languages, subtitles, speed (tracks.mkv: English + Urdu, both as sound and subtitles) ----

    private fun cues() = engine.player.currentCues.cues.joinToString { it.text.toString() }

    @Test fun audioLanguagesAndBuiltInSubtitlesCanBeChosen() {
        play(serve("tracks.mkv"))
        RobolectricUtil.runMainLooperUntil { engine.ui.value.audioTracks.size == 2 }
        val ui = engine.ui.value
        assertEquals(listOf("English · Mono", "Urdu · Mono"), ui.audioTracks.map { it.label })
        assertEquals(listOf("English", "Urdu"), ui.subtitleTracks.map { it.label })
        assertEquals("built-in subtitles start switched off", false, ui.subtitlesEnabled)

        engine.execute(Command.SelectTrack(TrackKind.AUDIO, ui.audioTracks[1].id), "phone")
        RobolectricUtil.runMainLooperUntil { engine.ui.value.audioTracks[1].selected }
        assertFalse(engine.ui.value.audioTracks[0].selected)

        engine.execute(Command.SetSubtitles(true), "phone")
        RobolectricUtil.runMainLooperUntil { engine.ui.value.subtitleTracks[0].selected }
        engine.execute(Command.SelectTrack(TrackKind.SUBTITLES, ui.subtitleTracks[1].id), "phone")
        RobolectricUtil.runMainLooperUntil { engine.ui.value.subtitleTracks[1].selected }
        engine.execute(Command.SetSubtitles(false), "phone")
        RobolectricUtil.runMainLooperUntil { engine.ui.value.subtitleTracks.none { it.selected } }
        assertEquals(engine.ui.value.subtitleTracks, engine.status().subtitleTracks)
    }

    @Test fun subtitleTimingCanBeShifted() {
        play(serve("tracks.mkv")) // "Hello" is shown from 2.0 to 4.0 s
        engine.pause()
        engine.setSubtitles(true)
        engine.seekTo(3_000)
        RobolectricUtil.runMainLooperUntil { cues() == "Hello" }
        engine.setSubtitleStyle(SubtitleStyle(delayMs = 1_500)) // now 3.5 to 5.5 s
        engine.seekTo(3_010)
        RobolectricUtil.runMainLooperUntil { cues() == "" }
        engine.seekTo(4_800)
        RobolectricUtil.runMainLooperUntil { cues() == "Hello" }
        engine.setSubtitleStyle(SubtitleStyle(delayMs = -1_500)) // now 0.5 to 2.5 s
        engine.seekTo(1_000)
        RobolectricUtil.runMainLooperUntil { cues() == "Hello" }
    }

    @Test fun speedAndTheRemotesMenu() {
        play(serve("tracks.mkv"))
        RobolectricUtil.runMainLooperUntil { engine.ui.value.audioTracks.size == 2 }
        engine.execute(Command.SetSpeed(1.5f), "phone")
        assertEquals(1.5f, engine.player.playbackParameters.speed)
        assertEquals(1.5f, engine.status().speed)

        press(KeyEvent.KEYCODE_DPAD_DOWN) // opens the menu on "Audio"
        assertEquals(MenuRow.AUDIO, engine.ui.value.menuRow)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        RobolectricUtil.runMainLooperUntil { engine.ui.value.audioTracks[1].selected }
        assertNull("◀ ▶ change the value, they don't skip", engine.ui.value.scrubMs)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(MenuRow.SUBTITLES, engine.ui.value.menuRow)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(MenuRow.SPEED, engine.ui.value.menuRow)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(1.25f, engine.status().speed)
        press(KeyEvent.KEYCODE_BACK)
        assertNull(engine.ui.value.menuRow)
        assertNotNull(engine.ui.value.item)
        engine.stop()
        assertEquals("the next cast is normal speed", 1f, engine.status().speed)
    }

    @Test fun pausingWhileReconnectingStaysPaused() {
        serve("seek.mp4")
        engine = PlaybackEngine(ApplicationProvider.getApplicationContext<Context>(), CoroutineScope(Dispatchers.Main.immediate))
        engine.execute(Command.Load(listOf(QueueItem("http://127.0.0.1:1/gone.mp4", "Gone", "video/mp4", MediaType.VIDEO))), "phone")
        RobolectricUtil.runMainLooperUntil({ engine.ui.value.warning?.startsWith("Reconnecting") == true }, 60_000, androidx.media3.common.util.Clock.DEFAULT)
        engine.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals(ReceiverState.PAUSED, engine.status().state)
        RobolectricUtil.runMainLooperUntil { engine.player.playbackState == Player.STATE_BUFFERING } // it tries again…
        assertFalse("…but doesn't start by itself", engine.player.playWhenReady)
        assertEquals(ReceiverState.PAUSED, engine.status().state)
        engine.execute(Command.Play, "phone")
        assertTrue(engine.player.playWhenReady)
        assertEquals(ReceiverState.LOADING, engine.status().state)
    }

    @Test fun boxesWithFixedVolumeStillReportAndChangeIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        engine = PlaybackEngine(context, CoroutineScope(Dispatchers.Main.immediate), isVolumeFixed = { true })
        engine.execute(Command.Load(listOf(QueueItem(serve("seek.mp4"), "Test", "video/mp4", MediaType.VIDEO, 150_000))), "phone")
        assertEquals("the phone shows a volume bar", 100, engine.status().volumePercent)
        engine.execute(Command.SetVolume(40), "phone")
        assertEquals(0.4f, engine.player.volume, 0.01f)
        engine.stop()
        assertEquals(40, engine.status().volumePercent)
    }

    @Test fun seekBeyondTheBufferFetchesThatPartOfTheFile() {
        play(serve("seek.mp4", slow = true))
        engine.execute(Command.Seek(140_000), "phone")
        awaitReady()
        assertTrue("at ${engine.player.currentPosition}", engine.player.currentPosition in 140_000..141_500)
        // The player asked the phone for bytes near the end, not the start again.
        assertTrue("ranges: $ranges", ranges.any { it != null && it.removePrefix("bytes=").substringBefore('-').toLong() > 300_000 })
    }

    @Test fun seekingWorksThroughTheOtherRouterTunnel() {
        val direct = serve("seek.mp4")
        val tv = TunnelServer(port = 0).apply { start() }.also { tunnelServer = it }
        val phone = TunnelClient("127.0.0.1", tv.listeningPort, http.listeningPort).also { tunnelClient = it }
        val port = phone.open()
        play(direct.replace(":${http.listeningPort}/", ":$port/"))
        engine.execute(Command.Seek(140_000), "phone")
        awaitReady()
        assertEquals(140_000, engine.player.currentPosition)
    }

    @Test fun aFileWithoutAnIndexKeepsPlayingInsteadOfRestarting() {
        play(serve("noindex.mkv"))
        RobolectricUtil.runMainLooperUntil { !engine.player.currentTimeline.isEmpty }
        assertFalse("test file should have no seek index", engine.player.isCurrentMediaItemSeekable)
        val before = engine.player.currentPosition
        engine.execute(Command.Seek(80_000), "phone")
        // Not sent back to 0:00, and the viewer is told why.
        assertTrue(engine.player.currentPosition >= before)
        assertNotNull(engine.ui.value.warning)
    }
}
