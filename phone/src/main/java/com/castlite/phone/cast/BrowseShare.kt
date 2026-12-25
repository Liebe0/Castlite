package com.castlite.phone.cast

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import com.castlite.phone.data.AppPrefs
import com.castlite.phone.data.WatchHistory
import com.castlite.phone.diagnostics.Diag
import com.castlite.phone.media.LibraryAccess
import com.castlite.phone.media.MediaKind
import com.castlite.phone.media.MediaLibrary
import com.castlite.phone.media.MediaResolver
import com.castlite.phone.media.PhoneLibrary
import com.castlite.phone.net.LanMonitor
import com.castlite.phone.server.BrowseSource
import com.castlite.phone.server.MediaServerService
import com.castlite.phone.server.ServerMonitor
import com.castlite.phone.server.ServerState
import com.castlite.protocol.Command
import com.castlite.protocol.PhoneVideo
import com.castlite.protocol.ReceiverClient
import com.castlite.protocol.ReceiverException
import com.castlite.protocol.TunnelProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * "Pick videos with the TV remote": lets the chosen CastLite TV list this phone's videos
 * and ask it to play one. Off by default. While it's on, the media server keeps running
 * (with its notification), so it works with the phone in a pocket.
 */
@SuppressLint("StaticFieldLeak") // application context only
object BrowseShare : BrowseSource {
    private lateinit var app: Context
    private lateinit var prefs: AppPrefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val thumbs = LruCache<Long, ByteArray>(300)

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun init(context: Context) {
        app = context.applicationContext
        prefs = AppPrefs(app)
        _enabled.value = prefs.browseFromTv
        scope.launch { keepLinked() }
    }

    /**
     * Brings the server back if browsing is on: when the app is opened and after an update.
     * Not from [init], because Android may start the app's process in the background, where
     * foreground services must not be started.
     */
    fun ensureRunning() {
        if (_enabled.value && ServerMonitor.state.value !is ServerState.Running) MediaServerService.start(app)
    }

    fun setEnabled(on: Boolean) {
        if (on == _enabled.value) return
        prefs.browseFromTv = on
        _enabled.value = on
        if (on) {
            MediaServerService.start(app)
        } else {
            // Tell every TV that knew us; ones that are off find out when their request is refused.
            val tvs = prefs.linkedTvs
            prefs.linkedTvs = emptyList()
            scope.launch(Dispatchers.IO) { tvs.forEach { tv -> runCatching { ReceiverClient(tv.host, tv.receiverPort).send(Command.LinkPhone(phoneName)) } } }
        }
    }

    /** Gives the chosen TV our address, again whenever the TV, the address or the port changes. */
    private suspend fun keepLinked() {
        combine(_enabled, CastManager.selectedDevice, ServerMonitor.state, LanMonitor(app).status.map { it.ipAddress }) { on, device, server, ip ->
            val port = (server as? ServerState.Running)?.port
            if (on && device?.protocol == CastProtocol.CASTLITE && port != null && ip != null) Triple(device, ip, port) else null
        }.distinctUntilChanged().collectLatest { target ->
            val (tv, ip, port) = target ?: return@collectLatest
            var route: MediaRoute? = null
            try {
                while (true) {
                    try {
                        val r = route ?: MediaRoutes.routeFor(tv, ip, port).also { route = it }
                        val url = r.map("http://$ip:$port/tv/$token")
                        withContext(Dispatchers.IO) { ReceiverClient(tv.host, tv.receiverPort).send(Command.LinkPhone(phoneName, url)) }
                        prefs.linkedTvs = prefs.linkedTvs.filterNot { it.id == tv.id } + tv
                        Diag.log("browse", "${tv.name} can browse this phone (${r.kind})")
                        awaitCancellation() // keeps a tunnel to a TV on another router open
                    } catch (e: IOException) {
                        Diag.log("browse", "Couldn't link ${tv.name}: ${e.message}")
                        if (e is ReceiverException && e.message.orEmpty().startsWith("Invalid command")) awaitCancellation() // TV app too old: asking again won't help
                        delay(30_000) // the TV may be off: try again now and then
                    }
                }
            } finally {
                route?.release()
            }
        }
    }

    // ---- BrowseSource (server threads) ------------------------------------------------------

    override val token: String?
        get() = if (!_enabled.value) null else prefs.browseToken ?: TunnelProtocol.newToken().also { prefs.browseToken = it }

    override val phoneName: String
        get() = Settings.Global.getString(app.contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: Build.MODEL

    override fun videos(): List<PhoneVideo> {
        val positions = WatchHistory.items.value.associate { it.media.displayName to it.positionMs }
        return PhoneLibrary(app).list(MediaKind.VIDEO, limit = 2_000).map { PhoneVideo(it.id, it.name, it.folder, it.durationMs, positions[it.name] ?: 0) }
    }

    override fun thumbnail(id: Long): ByteArray? {
        thumbs.get(id)?.let { return it }
        val item = PhoneLibrary(app).find(MediaKind.VIDEO, id) ?: return null
        val uri = Uri.parse(item.uri)
        val bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                app.contentResolver.loadThumbnail(uri, Size(480, 270), null)
            } else {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(app, uri)
                    r.getFrameAtTime(1_000_000)?.let { Bitmap.createScaledBitmap(it, 480, (480 * it.height / it.width).coerceAtLeast(1), true) }
                } finally {
                    r.release()
                }
            }
        } catch (e: Exception) {
            null
        } ?: return null
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray().also { thumbs.put(id, it) }
    }

    override fun play(id: Long, tvIp: String) {
        val library = PhoneLibrary(app)
        if (library.access(MediaKind.VIDEO) == LibraryAccess.NONE) throw IOException("CastLite on the phone may no longer see its videos. Open it and allow this.")
        val item = library.find(MediaKind.VIDEO, id) ?: throw IOException("That video is no longer on the phone")
        val media = MediaResolver(app).resolve(Uri.parse(item.uri), item.name, item.mimeType, item.sizeBytes) ?: throw IOException("The phone couldn't open that video")
        // Through a tunnel the request seems to come from the phone itself.
        val tv = prefs.linkedTvs.firstOrNull { it.host == tvIp }
        runBlocking(Dispatchers.Main) {
            val selected = CastManager.selectedDevice.value
            if (tv != null && tv.id != selected?.id) CastManager.select(tv)
            MediaLibrary.add(listOf(media))
            val index = MediaLibrary.items.value.indexOfFirst { it.contentUri == media.contentUri }
            Diag.log("browse", "TV asked for ${item.name}")
            // The remote can't answer "Resume?", so it simply carries on where it was stopped.
            CastManager.cast(index, WatchHistory.items.value.firstOrNull { it.media.displayName == item.name }?.positionMs ?: 0)
        }
    }
}
