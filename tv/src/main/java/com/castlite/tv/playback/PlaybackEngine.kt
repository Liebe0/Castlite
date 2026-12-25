package com.castlite.tv.playback

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.castlite.protocol.Command
import com.castlite.protocol.MediaType
import com.castlite.protocol.QueueItem
import com.castlite.protocol.ReceiverState
import com.castlite.protocol.ReceiverStatus
import com.castlite.protocol.RepeatMode
import com.castlite.protocol.SlideshowOptions
import com.castlite.protocol.SubtitleStyle
import com.castlite.protocol.TrackInfo
import com.castlite.protocol.TrackKind
import com.castlite.tv.TvLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.math.roundToInt

/** Rows of the playback menu, top to bottom. */
enum class MenuRow { AUDIO, SUBTITLES, SUBTITLE_SIZE, SUBTITLE_TIMING, SPEED }

/** Everything the TV screens render. */
data class TvUiState(
    val item: QueueItem? = null,
    /** Index in the phone's full queue. */
    val index: Int = -1,
    val count: Int = 0,
    val state: ReceiverState = ReceiverState.IDLE,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val error: String? = null,
    /** Non-fatal problem, e.g. "video format unsupported, playing audio only". */
    val warning: String? = null,
    val overlayVisible: Boolean = false,
    val slideshow: SlideshowOptions = SlideshowOptions(),
    val repeat: RepeatMode = RepeatMode.OFF,
    /** null = the current item has no subtitles. */
    val subtitlesEnabled: Boolean? = null,
    /** Title of the song playing behind a slideshow. */
    val musicTitle: String? = null,
    val volumePercent: Int? = null,
    /** IP of the phone that sent the last command. */
    val phone: String? = null,
    /** Shown on the idle screen after a session, e.g. "Finished playing". */
    val lastMessage: String? = null,
    /** Bumped to make the photo screen request the current photo again. */
    val imageAttempt: Int = 0,
    /** Audio languages and subtitle tracks of the current video. */
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val subtitleStyle: SubtitleStyle = SubtitleStyle(),
    val speed: Float = 1f,
    /** Where ◀ ▶ on the remote will jump to, while the key is held. */
    val scrubMs: Long? = null,
    /** The highlighted row of the playback menu (▼ on the remote), or null when it's closed. */
    val menuRow: MenuRow? = null,
) {
    val isIdle: Boolean get() = item == null
    val isPlaying: Boolean get() = state == ReceiverState.PLAYING
    val slideDurationMs: Long get() = slideshow.durationMs

    /** Video and photos need the TV screen; songs can keep playing in the background. */
    val needsScreen: Boolean get() = item != null && item.type != MediaType.AUDIO
}

/**
 * The receiver's brain: owns ExoPlayer, the queue and the photo slideshow, executes
 * commands from the phone and from the remote, and publishes [TvUiState].
 *
 * Must only be used on the main thread (ExoPlayer's application thread).
 */
@OptIn(UnstableApi::class) // decoder fallback is marked unstable but has been around for years
class PlaybackEngine(
    context: Context,
    private val scope: CoroutineScope,
    /** Boxes that pass the sound on unchanged and leave the volume to the TV. */
    private val isVolumeFixed: (AudioManager) -> Boolean = { it.isVolumeFixed },
) {

    private val audio = context.getSystemService(AudioManager::class.java)
    private val prefs = context.getSharedPreferences("player", Context.MODE_PRIVATE)
    private val subtitleDelay = SubtitleDelay()
    private val skip = SkipControl()
    private val seekGuard = SeekGuard()
    private var skipJob: Job? = null

    val player: ExoPlayer = ExoPlayer.Builder(
        context,
        // Falls back to another decoder (e.g. software) if the TV's primary one fails.
        CastLiteRenderers(context, subtitleDelay).setEnableDecoderFallback(true),
    )
        // Buffer up to 2 minutes ahead (default ~50 s) so short gaps — the phone locking,
        // Wi-Fi power-save, roaming — never reach the screen.
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(30_000, 120_000, 2_500, 5_000)
                .build(),
        )
        // Keep retrying the phone for a while instead of failing on the first timeouts.
        // Songs without a seek table can still be skipped through (position is estimated).
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(context, DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true))
                .setLoadErrorHandlingPolicy(PatientLoadErrorPolicy()),
        )
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true,
        )
        .build()

    private val _ui = MutableStateFlow(TvUiState(volumePercent = readVolume(), subtitleStyle = SubtitleStyle(sizePercent = prefs.getInt(PREF_SUBTITLE_SIZE, 100))))
    val ui: StateFlow<TvUiState> = _ui.asStateFlow()

    private var plan = QueuePlan(emptyList(), emptyList(), emptyList())
    private var cursor = QueueCursor()
    /** Remembered across items: the viewer turned subtitles off/on. */
    private var subtitlesWanted = true
    private var slideJob: Job? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempts = 0
    /** Times the current item stopped early and was continued (see resumeIfEndedEarly). */
    private var earlyEndRetries = 0
    private var overlayJob: Job? = null
    private var tickerJob: Job? = null

    init {
        // Downloads that fail and get retried are otherwise invisible: note them for diagnostics.
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadError(
                eventTime: AnalyticsListener.EventTime,
                loadEventInfo: LoadEventInfo,
                mediaLoadData: MediaLoadData,
                error: IOException,
                wasCanceled: Boolean,
            ) {
                TvLog.log("load", "Download from byte ${loadEventInfo.dataSpec.position} failed: ${error.javaClass.simpleName} ${error.message}")
            }
        })
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (plan.musicMode) return // background music: the photos drive the state
                _ui.update { it.copy(isBuffering = playbackState == Player.STATE_BUFFERING) }
                if (playbackState == Player.STATE_READY) {
                    checkSeekArrived()
                    reconnectAttempts = 0
                    _ui.update {
                        val cleared = if (it.warning == RECONNECTING) it.copy(warning = null) else it
                        if (cleared.state == ReceiverState.LOADING) cleared.copy(state = if (player.playWhenReady) ReceiverState.PLAYING else ReceiverState.PAUSED) else cleared
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    if (resumeIfEndedEarly()) return
                    advanceOrFinish()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (plan.musicMode) return
                if (isPlaying) {
                    _ui.update { it.copy(state = ReceiverState.PLAYING) }
                } else if (player.playbackState == Player.STATE_READY && !player.playWhenReady) {
                    _ui.update { it.copy(state = ReceiverState.PAUSED) }
                    showOverlay(autoHide = false)
                }
                syncPosition()
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                    TvLog.log("seek", "Player moved ${oldPosition.positionMs} → ${newPosition.positionMs} ms (reason $reason, seekable=${player.isCurrentMediaItemSeekable})")
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (plan.musicMode) _ui.update { it.copy(musicTitle = mediaItem?.mediaMetadata?.title?.toString()) }
            }

            override fun onPlayerError(error: PlaybackException) {
                TvLog.log("player", "Error ${error.errorCodeName}: ${error.message} (cause: ${error.cause?.message})")
                if (plan.musicMode) {
                    // A broken song shouldn't stop the slideshow.
                    _ui.update { it.copy(warning = "Background music stopped: ${PlaybackErrors.describe(error)}", musicTitle = null) }
                    return
                }
                slideJob?.cancel()
                // The phone may just be briefly unreachable (screen off, Wi-Fi power-save,
                // roaming): keep trying for a while before showing an error.
                if (PlaybackErrors.isNetwork(error) && reconnectAttempts < RECONNECT_DELAYS_MS.size) {
                    val wait = RECONNECT_DELAYS_MS[reconnectAttempts++]
                    _ui.update { it.copy(state = if (it.state == ReceiverState.PAUSED) it.state else ReceiverState.LOADING, warning = RECONNECTING, isBuffering = true) }
                    showOverlay(autoHide = false)
                    reconnectJob?.cancel()
                    reconnectJob = scope.launch {
                        delay(wait)
                        // Carries on at the same position, and stays paused if it was paused meanwhile.
                        player.prepare()
                    }
                    return
                }
                _ui.update { it.copy(state = ReceiverState.ERROR, error = PlaybackErrors.describe(error), isBuffering = false, warning = null) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (plan.musicMode) return
                val videoBroken = tracks.containsType(C.TRACK_TYPE_VIDEO) && !tracks.isTypeSupported(C.TRACK_TYPE_VIDEO)
                val audioBroken = tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO)
                if (videoBroken || audioBroken) TvLog.log("player", "Unsupported track(s): video=$videoBroken audio=$audioBroken")
                val audioTracks = trackList(tracks, C.TRACK_TYPE_AUDIO)
                val subtitleTracks = trackList(tracks, C.TRACK_TYPE_TEXT)
                _ui.update {
                    it.copy(
                        audioTracks = audioTracks,
                        subtitleTracks = subtitleTracks,
                        subtitlesEnabled = when {
                            subtitleTracks.isNotEmpty() -> subtitleTracks.any { t -> t.selected }
                            it.item?.subtitleUrl != null -> it.subtitlesEnabled
                            else -> null
                        },
                        warning = when {
                            videoBroken && !audioBroken -> "This TV can't decode the video track — playing sound only."
                            audioBroken && !videoBroken -> "This TV can't decode the audio track — playing without sound."
                            else -> null
                        },
                    )
                }
            }
        })
    }

    // ---- Commands from the phone -------------------------------------------------

    fun execute(command: Command, client: String) {
        TvLog.log("cmd", "${command::class.simpleName} from $client")
        _ui.update { it.copy(phone = client) }
        when (command) {
            is Command.Load -> load(command)
            Command.Play -> play()
            Command.Pause -> pause()
            Command.Stop -> stop("Stopped from the phone")
            Command.Next -> check(next()) { "Already at the last item" }
            Command.Previous -> previous()
            is Command.Seek -> seekTo(command.positionMs)
            is Command.JumpTo -> jumpTo(command.index)
            is Command.SetVolume -> setVolume(command.percent)
            is Command.SetRepeat -> _ui.update { it.copy(repeat = command.mode) }
            is Command.SetSubtitles -> setSubtitles(command.enabled)
            is Command.SelectTrack -> selectTrack(command.kind, command.id)
            is Command.SetSubtitleStyle -> setSubtitleStyle(command.style)
            is Command.SetSpeed -> setSpeed(command.speed)
            is Command.LinkPhone, is Command.SetWeather -> Unit // not about playback; see ReceiverRuntime
        }
    }

    /** Snapshot for `/api/status`. Safe to call from any thread (reads the StateFlow). */
    fun status(): ReceiverStatus {
        val s = _ui.value
        return ReceiverStatus(
            state = s.state,
            index = s.index,
            count = s.count,
            positionMs = s.positionMs,
            durationMs = s.durationMs,
            volumePercent = s.volumePercent,
            title = s.item?.title,
            type = s.item?.type,
            error = s.error ?: s.warning,
            repeat = s.repeat,
            subtitlesEnabled = s.subtitlesEnabled,
            audioTracks = s.audioTracks,
            subtitleTracks = s.subtitleTracks,
            subtitleStyle = s.subtitleStyle,
            speed = s.speed,
        )
    }

    private fun load(command: Command.Load) {
        require(command.items.isNotEmpty()) { "The queue is empty" }
        val options = command.slideshow ?: SlideshowOptions(durationMs = command.slideDurationMs)
        plan = QueuePlan.of(command.items, options.music)
        val start = plan.shownPosition(command.startIndex) ?: 0
        cursor = QueueCursor(plan.shown, start)
        _ui.update {
            it.copy(
                slideshow = options.copy(durationMs = options.durationMs.coerceIn(1_000, 120_000)),
                repeat = command.repeat,
                count = command.items.size,
                lastMessage = null,
                musicTitle = null,
            )
        }
        TvLog.log("queue", "Loaded ${command.items.size} item(s), start=${command.startIndex}, repeat=${command.repeat}, music=${plan.musicMode}")
        if (plan.musicMode) startMusic()
        startItem(command.startPositionMs)
        startTicker()
    }

    fun play() {
        val item = cursor.current ?: return
        if (item.type == MediaType.IMAGE) {
            _ui.update { it.copy(state = ReceiverState.PLAYING) }
            if (plan.musicMode) player.play()
            scheduleSlide()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (_ui.value.state == ReceiverState.ERROR) player.prepare()
            player.play()
            _ui.update { it.copy(state = if (player.playbackState == Player.STATE_READY) ReceiverState.PLAYING else ReceiverState.LOADING, error = null) }
        }
        showOverlay()
    }

    fun pause() {
        val item = cursor.current ?: return
        if (item.type == MediaType.IMAGE) {
            slideJob?.cancel()
            if (plan.musicMode) player.pause()
            _ui.update { it.copy(state = ReceiverState.PAUSED) }
        } else {
            player.pause()
            // Also while loading or reconnecting, when the player itself reports no change.
            _ui.update { if (it.state == ReceiverState.ERROR) it else it.copy(state = ReceiverState.PAUSED) }
        }
        showOverlay(autoHide = false)
    }

    fun togglePlayPause() = when (_ui.value.state) {
        ReceiverState.PLAYING, ReceiverState.LOADING -> pause()
        else -> play()
    }

    /** Ends the session and returns to the idle screen. */
    fun stop(message: String? = null) {
        slideJob?.cancel()
        reconnectJob?.cancel()
        reconnectAttempts = 0
        tickerJob?.cancel()
        cancelSkip()
        seekGuard.cancel()
        subtitleDelay.delayMs = 0
        player.stop()
        player.clearMediaItems()
        player.setPlaybackSpeed(1f)
        player.repeatMode = Player.REPEAT_MODE_OFF
        plan = QueuePlan(emptyList(), emptyList(), emptyList())
        cursor = QueueCursor()
        if (message != null) TvLog.log("queue", "Stopped: $message")
        _ui.update {
            TvUiState(
                volumePercent = readVolume(), phone = it.phone, lastMessage = message, slideshow = it.slideshow, repeat = it.repeat,
                subtitleStyle = SubtitleStyle(sizePercent = it.subtitleStyle.sizePercent),
            )
        }
    }

    /** The TV app went to the background: stop what needs the screen, keep music playing. */
    fun onScreenHidden() {
        if (_ui.value.needsScreen) stop("Stopped because CastLite was closed on the TV")
    }

    fun seekTo(positionMs: Long) {
        if (cursor.current?.type == MediaType.IMAGE) return
        val target = positionMs.coerceAtLeast(0)
        TvLog.log("seek", "Seek to $target ms from ${player.currentPosition} ms (duration ${player.duration}, state ${player.playbackState}, seekable ${player.isCurrentMediaItemSeekable})")
        // ExoPlayer "seeks" an unseekable stream by restarting it from 0:00. Keep playing instead.
        if (!player.currentTimeline.isEmpty && !player.isCurrentMediaItemSeekable) {
            TvLog.log("seek", "Ignored: this stream can't be seeked")
            _ui.update { it.copy(warning = "This video can't be skipped through (the file has no index).") }
            showOverlay()
            return
        }
        earlyEndRetries = 0
        seekGuard.onSeek(target)
        player.seekTo(target)
        syncPosition()
        showOverlay()
    }

    /**
     * Safety net: whatever the reason, if the player says it's near the start again right
     * after being sent somewhere else, load the video afresh at the wanted position.
     */
    private fun checkSeekArrived() {
        val item = cursor.current ?: return
        when (seekGuard.onReady(player.currentPosition)) {
            SeekGuard.Verdict.OK -> Unit
            SeekGuard.Verdict.RETRY -> {
                TvLog.log("seek", "Landed at ${player.currentPosition} ms instead of ${seekGuard.target} ms — reloading at that position")
                player.setMediaItem(mediaItemFor(item), seekGuard.target)
                player.prepare()
            }
            SeekGuard.Verdict.GIVE_UP -> {
                TvLog.log("seek", "Still at ${player.currentPosition} ms after reloading (seekable ${player.isCurrentMediaItemSeekable})")
                _ui.update { it.copy(warning = "This video can't be skipped through.") }
                showOverlay()
            }
        }
    }

    /**
     * ExoPlayer reached the end of the stream well before the end of the video: the phone
     * stopped sending (connection cut, phone busy) rather than the video finishing. Carry on
     * from there instead of moving on — with repeat on, that would restart at 0:00. A file
     * whose real length is shorter than it claims ends for good after a couple of tries.
     */
    private fun resumeIfEndedEarly(): Boolean {
        val duration = player.duration
        val position = player.currentPosition
        if (!EndCheck.isPremature(position, duration) || earlyEndRetries >= EARLY_END_RETRIES) return false
        earlyEndRetries++
        TvLog.log("player", "Stream ended at $position ms of $duration ms — continuing from there (try $earlyEndRetries)")
        player.seekTo(position)
        player.playWhenReady = true
        return true
    }

    // ---- ◀ ▶ on the remote --------------------------------------------------------

    /** One press or key repeat; the jump is made shortly after the key is released. */
    private fun skipPress(direction: Int, event: KeyEvent) {
        if (!player.currentTimeline.isEmpty && !player.isCurrentMediaItemSeekable) return seekTo(player.currentPosition) // explains why
        val duration = player.duration.takeIf { it != C.TIME_UNSET } ?: 0
        val target = skip.onPress(direction, event.repeatCount > 0, player.currentPosition, duration, event.eventTime)
        _ui.update { it.copy(scrubMs = target) }
        showOverlay(autoHide = false)
        // Normally replaced by the key-up; covers remotes that never send one.
        commitSkipAfter(SKIP_NO_RELEASE_MS)
    }

    private fun commitSkipAfter(delayMs: Long) {
        skipJob?.cancel()
        skipJob = scope.launch {
            delay(delayMs)
            commitSkip()
        }
    }

    private fun commitSkip() {
        val target = skip.targetMs ?: return
        cancelSkip()
        seekTo(target)
    }

    private fun cancelSkip() {
        skipJob?.cancel()
        skip.clear()
        _ui.update { it.copy(scrubMs = null) }
    }

    // ---- Audio languages, subtitles, speed ------------------------------------------

    private fun trackList(tracks: Tracks, type: Int): List<TrackInfo> {
        val list = mutableListOf<TrackInfo>()
        tracks.groups.forEachIndexed { g, group ->
            if (group.type != type) return@forEachIndexed
            for (t in 0 until group.length) {
                if (!group.isTrackSupported(t)) continue
                val f = group.getTrackFormat(t)
                val label = TrackLabels.of(
                    number = list.size + 1,
                    language = f.language,
                    title = f.label ?: if (type == C.TRACK_TYPE_TEXT && f.id?.contains(EXTERNAL_SUBTITLE_ID) == true) "Subtitle file" else null,
                    channels = if (type == C.TRACK_TYPE_AUDIO) f.channelCount.coerceAtLeast(0) else 0,
                    forced = f.selectionFlags and C.SELECTION_FLAG_FORCED != 0,
                )
                list += TrackInfo("$g:$t", label, group.isTrackSelected(t))
            }
        }
        return list
    }

    fun selectTrack(kind: TrackKind, id: String) {
        val (g, t) = id.split(':').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 2 } ?: throw IllegalArgumentException("Unknown track")
        val type = if (kind == TrackKind.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        val group = player.currentTracks.groups.getOrNull(g)?.takeIf { it.type == type && t in 0 until it.length }
            ?: throw IllegalArgumentException("That track isn't in this video")
        val language = group.getTrackFormat(t).language
        TvLog.log("tracks", "$kind → $id ($language)")
        if (kind == TrackKind.SUBTITLES) subtitlesWanted = true
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, t))
            // The next episode uses the same language.
            .apply { if (kind == TrackKind.AUDIO) setPreferredAudioLanguage(language) else setPreferredTextLanguage(language) }
            .build()
        showOverlay()
    }

    fun setSubtitleStyle(style: SubtitleStyle) {
        val s = style.coerced()
        subtitleDelay.delayMs = s.delayMs
        prefs.edit().putInt(PREF_SUBTITLE_SIZE, s.sizePercent).apply()
        _ui.update { it.copy(subtitleStyle = s) }
        showOverlay()
    }

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.25f, 3f)
        player.setPlaybackSpeed(s)
        _ui.update { it.copy(speed = s) }
        showOverlay()
    }

    // ---- Playback menu (▼ on the remote) ------------------------------------------------

    private fun menuRows(): List<MenuRow> {
        val s = _ui.value
        return listOfNotNull(
            MenuRow.AUDIO.takeIf { s.audioTracks.size > 1 },
            MenuRow.SUBTITLES.takeIf { s.subtitleTracks.isNotEmpty() },
            MenuRow.SUBTITLE_SIZE.takeIf { s.subtitlesEnabled == true },
            MenuRow.SUBTITLE_TIMING.takeIf { s.subtitlesEnabled == true },
            MenuRow.SPEED,
        )
    }

    /** Keys while the menu is open. Returns false for keys the menu doesn't use. */
    private fun handleMenuKey(keyCode: Int): Boolean {
        val row = _ui.value.menuRow ?: return false
        val rows = menuRows()
        val at = rows.indexOf(row).coerceAtLeast(0)
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> _ui.update { it.copy(menuRow = rows[(at + 1).coerceAtMost(rows.lastIndex)]) }
            KeyEvent.KEYCODE_DPAD_UP -> if (at == 0) closeMenu() else _ui.update { it.copy(menuRow = rows[at - 1]) }
            KeyEvent.KEYCODE_DPAD_LEFT -> changeMenuValue(row, -1)
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> changeMenuValue(row, 1)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU -> closeMenu()
            else -> return false
        }
        showOverlay(autoHide = false)
        if (_ui.value.menuRow == null) showOverlay()
        return true
    }

    private fun openMenu() {
        cancelSkip()
        _ui.update { it.copy(menuRow = menuRows().first()) }
        showOverlay(autoHide = false)
    }

    private fun closeMenu() = _ui.update { it.copy(menuRow = null) }

    private fun changeMenuValue(row: MenuRow, direction: Int) {
        val s = _ui.value
        when (row) {
            MenuRow.AUDIO -> cycle(s.audioTracks, direction, allowOff = false)?.let { selectTrack(TrackKind.AUDIO, it.id) }
            MenuRow.SUBTITLES -> {
                val next = cycle(s.subtitleTracks, direction, allowOff = true)
                if (next == null) setSubtitles(false) else selectTrack(TrackKind.SUBTITLES, next.id)
            }
            MenuRow.SUBTITLE_SIZE -> setSubtitleStyle(s.subtitleStyle.copy(sizePercent = s.subtitleStyle.sizePercent + direction * 10))
            MenuRow.SUBTITLE_TIMING -> setSubtitleStyle(s.subtitleStyle.copy(delayMs = s.subtitleStyle.delayMs + direction * 250))
            MenuRow.SPEED -> {
                val i = SPEEDS.indexOfFirst { it >= s.speed - 0.01f }.let { if (it < 0) SPEEDS.lastIndex else it }
                setSpeed(SPEEDS[(i + direction).coerceIn(SPEEDS.indices)])
            }
        }
    }

    /** The track after (or before) the selected one; null = "Off" when [allowOff]. */
    private fun cycle(tracks: List<TrackInfo>, direction: Int, allowOff: Boolean): TrackInfo? {
        if (tracks.isEmpty()) return null
        val options: List<TrackInfo?> = if (allowOff) listOf(null) + tracks else tracks
        val current = options.indexOfFirst { it?.selected == true }.coerceAtLeast(0)
        return options[(current + direction).mod(options.size)]
    }

    /** Next item; with repeat-all it wraps around. Returns false at the end of the queue. */
    fun next(): Boolean {
        if (!cursor.next()) {
            if (_ui.value.repeat != RepeatMode.ALL || cursor.items.isEmpty()) return false
            cursor.jumpTo(0)
        }
        startItem(0)
        return true
    }

    fun previous() {
        val pos = if (cursor.current?.type == MediaType.IMAGE) 0 else player.currentPosition
        cursor.previous(pos)
        startItem(0)
    }

    fun jumpTo(fullQueueIndex: Int) {
        val position = plan.shownPosition(fullQueueIndex)
            ?: throw IllegalArgumentException("That song is the slideshow's background music")
        cursor.jumpTo(position)
        startItem(0)
    }

    fun setVolume(percent: Int) {
        val p = percent.coerceIn(0, 100)
        if (audio != null && !isVolumeFixed(audio)) {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (p / 100f * max).roundToInt(), AudioManager.FLAG_SHOW_UI)
        } else {
            // HDMI boxes often have fixed system volume: scale the player instead.
            player.volume = p / 100f
        }
        _ui.update { it.copy(volumePercent = p) }
    }

    fun setSubtitles(enabled: Boolean) {
        subtitlesWanted = enabled
        applySubtitlePreference()
        val tracks = _ui.value.subtitleTracks
        // Turning them on when the video didn't choose any itself: take the first track.
        if (enabled && tracks.isNotEmpty() && tracks.none { it.selected }) selectTrack(TrackKind.SUBTITLES, tracks.first().id)
        _ui.update { if (it.subtitlesEnabled != null) it.copy(subtitlesEnabled = enabled) else it }
        showOverlay()
    }

    private fun applySubtitlePreference() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitlesWanted)
            .build()
    }

    // ---- Image callbacks from the UI -------------------------------------------------

    fun onImageShown(url: String) {
        if (cursor.current?.url != url) return
        reconnectAttempts = 0
        _ui.update { if (it.warning == RECONNECTING) it.copy(warning = null) else it }
        _ui.update { if (it.state == ReceiverState.LOADING) it.copy(state = ReceiverState.PLAYING) else it }
        if (_ui.value.state == ReceiverState.PLAYING) scheduleSlide()
    }

    fun onImageFailed(url: String, reason: String?) {
        if (cursor.current?.url != url) return
        // Probably a short network hiccup: ask for the same photo again a few times.
        if (reconnectAttempts < IMAGE_RETRY_DELAYS_MS.size) {
            val wait = IMAGE_RETRY_DELAYS_MS[reconnectAttempts++]
            slideJob?.cancel()
            _ui.update { it.copy(warning = RECONNECTING) }
            reconnectJob?.cancel()
            reconnectJob = scope.launch {
                delay(wait)
                if (cursor.current?.url == url) _ui.update { it.copy(imageAttempt = it.imageAttempt + 1) }
            }
            return
        }
        TvLog.log("photo", "Couldn't load $url: $reason")
        _ui.update {
            it.copy(state = ReceiverState.ERROR, warning = null, error = "Couldn't show this photo" + (reason?.let { r -> " ($r)" } ?: "") + ".")
        }
        // Keep a slideshow going past a broken photo.
        scope.launch {
            delay(3_000)
            if (cursor.current?.url == url && _ui.value.state == ReceiverState.ERROR) advanceOrFinish()
        }
    }

    // ---- Remote control ---------------------------------------------------------------

    /** Handles a remote/D-pad key while something is on screen. Returns true if consumed. */
    fun handleKey(event: KeyEvent): Boolean {
        if (_ui.value.isIdle) return false
        if (event.action != KeyEvent.ACTION_DOWN) {
            if (skip.targetMs != null && event.keyCode in SKIP_KEYS) commitSkipAfter(SKIP_SETTLE_MS)
            return event.keyCode in HANDLED_KEYS
        }
        if (handleMenuKey(event.keyCode)) return true
        val isImage = cursor.current?.type == MediaType.IMAGE
        if (skip.targetMs != null && event.keyCode !in SKIP_KEYS) {
            when (event.keyCode) {
                // OK jumps right away, BACK changes its mind.
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> return true.also { commitSkip() }
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> return true.also { cancelSkip(); showOverlay() }
                else -> cancelSkip()
            }
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_HEADSETHOOK,
            -> if (_ui.value.state == ReceiverState.ERROR) next() else togglePlayPause()
            KeyEvent.KEYCODE_MEDIA_PLAY -> play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pause()
            KeyEvent.KEYCODE_MEDIA_STOP -> stop("Stopped")
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD ->
                if (isImage || _ui.value.state == ReceiverState.ERROR) next() else skipPress(1, event)
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND ->
                if (isImage) previous() else skipPress(-1, event)
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> previous()
            KeyEvent.KEYCODE_CAPTIONS -> _ui.value.subtitlesEnabled?.let { setSubtitles(!it) }
            KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> changeMenuValue(MenuRow.AUDIO, 1)
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> if (isImage) showOverlay() else openMenu()
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_INFO -> showOverlay()
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                if (_ui.value.overlayVisible && _ui.value.state == ReceiverState.PLAYING) hideOverlay() else stop("Stopped")
            }
            else -> return false
        }
        return true
    }

    fun release() {
        slideJob?.cancel()
        tickerJob?.cancel()
        player.release()
    }

    // ---- Internals ------------------------------------------------------------------------

    private fun startMusic() {
        player.setMediaItems(plan.music.map { mediaItemFor(it) })
        player.repeatMode = Player.REPEAT_MODE_ALL
        player.prepare()
        player.playWhenReady = true
        _ui.update { it.copy(musicTitle = plan.music.first().title) }
    }

    private fun mediaItemFor(item: QueueItem): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(item.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).build())
        // Streaming playlists from web links need their type spelled out.
        when {
            item.mimeType.contains("mpegurl", ignoreCase = true) || item.url.substringBefore('?').endsWith(".m3u8") ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val subUrl = item.subtitleUrl
        if (subUrl != null) {
            val mime = when {
                item.subtitleMimeType?.contains("vtt") == true || subUrl.endsWith(".vtt") -> MimeTypes.TEXT_VTT
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            builder.setSubtitleConfigurations(
                listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                        .setMimeType(mime)
                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                        .setLanguage("und")
                        .setId(EXTERNAL_SUBTITLE_ID)
                        .build(),
                ),
            )
        }
        return builder.build()
    }

    private fun startItem(startPositionMs: Long) {
        val item = cursor.current ?: return
        slideJob?.cancel()
        reconnectJob?.cancel()
        reconnectAttempts = 0
        earlyEndRetries = 0
        cancelSkip()
        subtitleDelay.delayMs = 0
        TvLog.log("queue", "Start #${cursor.index} \"${item.title}\" at $startPositionMs ms")
        _ui.update {
            it.copy(
                item = item,
                index = plan.fullIndex.getOrElse(cursor.index) { cursor.index },
                state = ReceiverState.LOADING,
                positionMs = 0,
                durationMs = item.durationMs,
                error = null,
                warning = null,
                lastMessage = null,
                subtitlesEnabled = if (item.subtitleUrl != null) subtitlesWanted else null,
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                subtitleStyle = it.subtitleStyle.copy(delayMs = 0),
                menuRow = null,
            )
        }
        if (item.type == MediaType.IMAGE) {
            // Photos are drawn by Compose (Coil); the photo screen reports back via onImageShown().
            if (!plan.musicMode) {
                player.stop()
                player.clearMediaItems()
            }
        } else {
            // Track picks belong to the previous file; language preferences stay.
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides().build()
            applySubtitlePreference()
            player.repeatMode = Player.REPEAT_MODE_OFF
            if (startPositionMs > 0) seekGuard.onSeek(startPositionMs) else seekGuard.cancel()
            player.setMediaItem(mediaItemFor(item), startPositionMs.coerceAtLeast(0))
            player.prepare()
            player.playWhenReady = true
        }
        showOverlay()
    }

    private fun advanceOrFinish() {
        val repeat = _ui.value.repeat
        if (repeat == RepeatMode.ONE) {
            startItem(0)
            return
        }
        if (next()) return
        slideJob?.cancel()
        if (cursor.current?.type == MediaType.IMAGE) {
            // Leave the last photo up (music keeps playing).
            _ui.update { it.copy(state = ReceiverState.ENDED) }
        } else {
            stop("Finished playing")
            // Back on the idle screen, but tell the phone the queue finished (vs. was stopped).
            _ui.update { it.copy(state = ReceiverState.ENDED) }
        }
    }

    private fun scheduleSlide() {
        slideJob?.cancel()
        val forIndex = cursor.index
        slideJob = scope.launch {
            delay(_ui.value.slideDurationMs)
            if (cursor.index == forIndex && _ui.value.state == ReceiverState.PLAYING) advanceOrFinish()
        }
    }

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                syncPosition()
                delay(500)
            }
        }
    }

    private fun syncPosition() {
        if (cursor.current == null || cursor.current?.type == MediaType.IMAGE) return
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
        _ui.update {
            it.copy(
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = duration ?: it.durationMs,
                volumePercent = readVolume(),
            )
        }
    }

    private fun showOverlay(autoHide: Boolean = true) {
        _ui.update { it.copy(overlayVisible = true) }
        overlayJob?.cancel()
        if (autoHide) {
            overlayJob = scope.launch {
                delay(OVERLAY_TIMEOUT_MS)
                if (_ui.value.state == ReceiverState.PLAYING) hideOverlay()
            }
        }
    }

    private fun hideOverlay() {
        overlayJob?.cancel()
        _ui.update { it.copy(overlayVisible = false) }
    }

    private fun readVolume(): Int? {
        val a = audio ?: return null
        // Boxes that leave the volume to the TV: ours is the player's own (see setVolume).
        if (isVolumeFixed(a)) return (player.volume * 100).roundToInt()
        val max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC).takeIf { it > 0 } ?: return null
        return (a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()
    }

    private companion object {
        /** Quick presses of ◀ ▶ within this time add up to one jump. */
        const val SKIP_SETTLE_MS = 350L
        /** Longer than the pause before a held key starts repeating. */
        const val SKIP_NO_RELEASE_MS = 900L
        const val EXTERNAL_SUBTITLE_ID = "castlite-subtitles"
        const val PREF_SUBTITLE_SIZE = "subtitle_size"
        val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        val SKIP_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
        )
        const val EARLY_END_RETRIES = 2
        const val OVERLAY_TIMEOUT_MS = 4_000L
        const val RECONNECTING = "Reconnecting to your phone…"
        /** After ExoPlayer's own retries give up, try again this many times (~1 min more). */
        val RECONNECT_DELAYS_MS = longArrayOf(3_000, 6_000, 10_000, 15_000, 20_000)
        val IMAGE_RETRY_DELAYS_MS = longArrayOf(1_500, 3_000, 5_000, 8_000)
        val HANDLED_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE,
        )
    }
}
