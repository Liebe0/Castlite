package com.castlite.tv.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import com.castlite.protocol.SlideTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.castlite.protocol.ReceiverState
import com.castlite.tv.ReceiverInfoState
import com.castlite.tv.playback.TvUiState
import com.castlite.protocol.Titles
import com.castlite.protocol.WeatherNow
import com.castlite.updater.UpdateState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** TV-safe margins (overscan): 5% horizontally, ~5% vertically. */
private val SafeH = 56.dp
private val SafeV = 32.dp

// =====================================================================================
// Idle: "Ready to cast"
// =====================================================================================

/**
 * Waiting for a phone: a living animated background with the connect card. After a few
 * quiet minutes ([ambient]) it turns into a big wandering clock (see IdleScene.kt).
 */
@Composable
fun IdleScreen(
    info: ReceiverInfoState,
    lastMessage: String?,
    update: UpdateState = UpdateState.Idle,
    version: String = "",
    ambient: Boolean = false,
    /** The user's own photos for the background (sent from the phone). */
    photos: List<java.io.File> = emptyList(),
    weather: WeatherNow? = null,
    /** A phone whose videos can be browsed with OK. */
    phone: String? = null,
) {
    val time = rememberSceneTime()
    Box(Modifier.fillMaxSize()) {
        if (photos.isEmpty()) LivingBackground(time) else PhotoBackdrop(photos, dimmed = !ambient)
        Crossfade(targetState = ambient, animationSpec = tween(1_200), label = "ambient") { isAmbient ->
            when {
                isAmbient && photos.isNotEmpty() -> PhotoAmbientScene(info, update, weather, time)
                isAmbient -> AmbientScene(info, update, time, weather)
                else -> ConnectLayout(info, lastMessage, update, version, time, weather, phone)
            }
        }
    }
}

@Composable
private fun ConnectLayout(
    info: ReceiverInfoState,
    lastMessage: String?,
    update: UpdateState,
    version: String,
    time: androidx.compose.runtime.State<Float>,
    weather: WeatherNow?,
    phone: String?,
) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = SafeH, vertical = SafeV)) {
            // Top bar: logo + clock.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(36.dp)
                Spacer(Modifier.width(14.dp))
                Text("CastLite", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TvPalette.TextPrimary)
                if (version.isNotEmpty()) {
                    Spacer(Modifier.width(10.dp))
                    Text("v$version", fontSize = 15.sp, color = TvPalette.TextTertiary)
                }
                Spacer(Modifier.weight(1f))
                UpdatePill(update)
                Spacer(Modifier.width(20.dp))
                weather?.let {
                    Text("${it.symbol} ${it.text}", fontSize = 24.sp, fontWeight = FontWeight.Medium, color = TvPalette.TextSecondary)
                    Spacer(Modifier.width(20.dp))
                }
                Clock()
            }

            Spacer(Modifier.weight(1f))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    StatusPill(info)
                    Spacer(Modifier.height(20.dp))
                    Text(
                        "Ready to cast",
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = TvPalette.TextPrimary,
                        letterSpacing = (-1).sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Open CastLite on your phone and choose “${info.deviceName}”.",
                        fontSize = 22.sp,
                        color = TvPalette.TextSecondary,
                    )
                    if (phone != null) {
                        Spacer(Modifier.height(20.dp))
                        BrowseHint(phone)
                    }
                    if (lastMessage != null) {
                        Spacer(Modifier.height(20.dp))
                        Text(lastMessage, fontSize = 18.sp, color = TvPalette.Cyan)
                    }
                }
                Spacer(Modifier.width(40.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    CastWaves(time, Modifier.matchParentSize())
                    AddressCard(info, Modifier.fillMaxWidth())
                }
            }

            Spacer(Modifier.weight(1f))

            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                StepCard(1, Icons.Filled.PhoneAndroid, "Open CastLite", "on your phone", Modifier.weight(1f))
                StepCard(2, Icons.Filled.VideoLibrary, "Pick media", "video · photo · music", Modifier.weight(1f))
                StepCard(3, Icons.Filled.Tv, "Choose this TV", "or scan the code", Modifier.weight(1f))
            }
        }
    }
}

/** "OK  Browse Pixel 8": the linked phone's videos can be picked with the remote. */
@Composable
private fun BrowseHint(phone: String) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(TvPalette.Cyan.copy(alpha = 0.14f)).border(1.dp, TvPalette.Cyan.copy(alpha = 0.5f), RoundedCornerShape(50))
            .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("OK", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0A0D14), modifier = Modifier.clip(RoundedCornerShape(50)).background(TvPalette.Cyan).padding(horizontal = 14.dp, vertical = 5.dp))
        Spacer(Modifier.width(14.dp))
        Text("Videos on $phone", fontSize = 19.sp, color = TvPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Small status chip for the self-updater; OK on the remote acts on it (or checks now). */
@Composable
internal fun UpdatePill(update: UpdateState) {
    val (text, highlight) = when (update) {
        UpdateState.Checking -> "Checking for updates…" to false
        is UpdateState.UpToDate -> {
            val time = remember(update.checkedAtMs) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(update.checkedAtMs)) }
            "Up to date · checked $time" to null
        }
        is UpdateState.Downloading -> "Downloading update ${(update.progress * 100).toInt()}%" to false
        is UpdateState.ReadyToInstall -> "Update ${update.version} ready · press OK" to true
        is UpdateState.NeedsPermission -> "Update ready · press OK to allow installing" to true
        is UpdateState.Installing -> "Installing update…" to false
        is UpdateState.Failed -> "Update check failed · press OK to retry" to false
        UpdateState.Idle -> return
    }
    // null = quiet (up to date), false = in progress, true = needs the user.
    val color = when (highlight) {
        true -> TvPalette.Cyan
        false -> TvPalette.TextSecondary
        null -> TvPalette.TextTertiary
    }
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 15.sp, color = color, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StatusPill(info: ReceiverInfoState) {
    val ok = info.listening && info.ipAddress != null
    val color = if (ok) TvPalette.Success else TvPalette.Error
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulsingDot(color, animate = ok)
        Spacer(Modifier.width(10.dp))
        Text(
            when {
                info.serverError != null -> info.serverError
                info.ipAddress == null -> "Not connected to a network"
                info.listening -> "Waiting for your phone"
                else -> "Starting…"
            },
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}

@Composable
private fun AddressCard(info: ReceiverInfoState, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(28.dp))
            .background(TvPalette.Surface.copy(alpha = 0.85f))
            .border(1.dp, Brush.linearGradient(listOf(TvPalette.Cyan.copy(alpha = 0.5f), TvPalette.Violet.copy(alpha = 0.5f))), RoundedCornerShape(28.dp))
            .padding(28.dp),
    ) {
        Text("CONNECT YOUR PHONE", fontSize = 14.sp, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold, color = TvPalette.TextTertiary)
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ip = info.ipAddress
            if (ip != null) {
                // Scan with CastLite (Choose a TV → Scan TV code) or the phone's camera app.
                QrCode(com.castlite.protocol.TvQrCode.build(ip, info.port, info.deviceName), Modifier.size(132.dp))
                Spacer(Modifier.width(22.dp))
            }
            Column {
                Text(
                    ip ?: "—",
                    // Long addresses (e.g. 192.168.100.200) get a smaller size so they stay on one line.
                    fontSize = if ((ip?.length ?: 0) > 13) 24.sp else 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvPalette.TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(4.dp))
                Text("port ${info.port}", fontSize = 16.sp, fontFamily = FontFamily.Monospace, color = TvPalette.Cyan)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (ip != null) "Scan with CastLite on the phone. On a computer, open $ip:${info.port} in a browser." else "Connect the TV to Wi-Fi or Ethernet.",
                    fontSize = 15.sp,
                    color = TvPalette.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun StepCard(number: Int, icon: ImageVector, title: String, subtitle: String, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(22.dp)).background(TvPalette.Surface.copy(alpha = 0.7f))
            .border(1.dp, TvPalette.Outline, RoundedCornerShape(22.dp))
            .padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(TvPalette.Accent),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = Color(0xFF0A0D14), modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.width(16.dp))
        Column {
            Text("STEP $number", fontSize = 12.sp, letterSpacing = 1.5.sp, color = TvPalette.TextTertiary, fontWeight = FontWeight.SemiBold)
            Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = TvPalette.TextPrimary)
            Text(subtitle, fontSize = 15.sp, color = TvPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Logo(size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 3.5f)).background(TvPalette.Accent),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.Cast, contentDescription = null, tint = Color(0xFF0A0D14), modifier = Modifier.size(size * 0.58f)) }
}

@Composable
private fun Clock() {
    val inPreview = LocalInspectionMode.current
    var now by remember { mutableStateOf(if (inPreview) 0L else System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (!inPreview) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }
    val text = if (inPreview) "20:45" else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now))
    Text(text, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = TvPalette.TextSecondary)
}

@Composable
private fun PulsingDot(color: Color, animate: Boolean) {
    val t = rememberInfiniteTransition(label = "dot")
    val a by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Box(Modifier.size(10.dp).alpha(if (animate) a else 1f).clip(CircleShape).background(color))
}

/** Two big soft colour blobs drifting slowly behind the idle screen. */
@Composable
fun AmbientBackground(colors: List<Color> = listOf(TvPalette.Violet, TvPalette.Cyan)) {
    val t = rememberInfiniteTransition(label = "ambient")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1020), TvPalette.Background)))
        val w = size.width
        val h = size.height
        drawCircle(
            Brush.radialGradient(
                listOf(colors[0].copy(alpha = 0.30f), Color.Transparent),
                center = Offset(w * (0.78f + 0.08f * drift), h * (0.18f + 0.1f * drift)),
                radius = w * 0.45f,
            ),
            radius = w * 0.45f,
            center = Offset(w * (0.78f + 0.08f * drift), h * (0.18f + 0.1f * drift)),
        )
        drawCircle(
            Brush.radialGradient(
                listOf(colors[1].copy(alpha = 0.18f), Color.Transparent),
                center = Offset(w * (0.12f + 0.1f * drift), h * (0.95f - 0.1f * drift)),
                radius = w * 0.40f,
            ),
            radius = w * 0.40f,
            center = Offset(w * (0.12f + 0.1f * drift), h * (0.95f - 0.1f * drift)),
        )
    }
}

// =====================================================================================
// Video
// =====================================================================================

/** [surface] is ExoPlayer's view; the overlay with title and progress is drawn on top. */
@Composable
fun VideoScreen(ui: TvUiState, surface: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        surface()
        if (ui.state == ReceiverState.LOADING || ui.isBuffering) {
            Box(Modifier.align(Alignment.Center)) { Spinner() }
        }
        AnimatedVisibility(
            visible = ui.overlayVisible || ui.state == ReceiverState.PAUSED,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(400)),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlaybackOverlay(ui)
        }
    }
}

@Composable
private fun PlaybackOverlay(ui: TvUiState) {
    Box(Modifier.fillMaxSize()) {
        // Top scrim: title and position in the queue.
        Box(
            Modifier.fillMaxWidth().height(180.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent))),
        )
        Row(Modifier.padding(horizontal = SafeH, vertical = SafeV), verticalAlignment = Alignment.CenterVertically) {
            Logo(32.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(Titles.pretty(ui.item?.title ?: ""), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (ui.count > 1) Text("${ui.index + 1} of ${ui.count}", fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.End) {
                Clock()
                val left = ui.durationMs - ui.positionMs
                if (left > 60_000) {
                    val end = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + (left / ui.speed).toLong()))
                    Text("Ends at $end", fontSize = 16.sp, color = Color.White.copy(alpha = 0.7f))
                }
            }
        }

        if (ui.state == ReceiverState.PAUSED) {
            Box(
                Modifier.align(Alignment.Center).size(112.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))
                    .border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Pause, contentDescription = "Paused", tint = Color.White, modifier = Modifier.size(56.dp)) }
        }

        // Bottom scrim: progress bar and remote hints.
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(start = SafeH, end = SafeH, bottom = SafeV, top = 80.dp),
        ) {
            ui.warning?.let { Warning(it); Spacer(Modifier.height(16.dp)) }
            ui.scrubMs?.let { ScrubTarget(it, it - ui.positionMs); Spacer(Modifier.height(16.dp)) }
            ui.menuRow?.let { PlaybackMenu(ui, it); Spacer(Modifier.height(20.dp)) }
            ProgressBar(ui.scrubMs ?: ui.positionMs, ui.durationMs)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ui.isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text("${fmt(ui.positionMs)} / ${fmt(ui.durationMs)}", fontSize = 18.sp, color = Color.White, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.weight(1f))
                if (ui.scrubMs != null) {
                    Hint("HOLD", "go faster")
                    Spacer(Modifier.width(20.dp))
                    Hint("BACK", "cancel")
                } else if (ui.menuRow == null) {
                    Hint("OK", if (ui.state == ReceiverState.PAUSED) "play" else "pause")
                    Spacer(Modifier.width(20.dp))
                    Hint("◀ ▶", "skip")
                    Spacer(Modifier.width(20.dp))
                    Hint("▼", if (ui.audioTracks.size > 1 || ui.subtitleTracks.isNotEmpty()) "audio & subtitles" else "speed")
                    Spacer(Modifier.width(20.dp))
                    Hint("BACK", "stop")
                }
            }
        }
    }
}

// =====================================================================================
// Audio
// =====================================================================================

@Composable
fun AudioScreen(ui: TvUiState) {
    Box(Modifier.fillMaxSize()) {
        AmbientBackground(listOf(TvPalette.Pink, TvPalette.Violet))
        Row(
            Modifier.fillMaxSize().padding(horizontal = SafeH * 1.5f, vertical = SafeV),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SpinningDisc(spinning = ui.isPlaying, size = 340.dp)
            Spacer(Modifier.width(64.dp))
            Column(Modifier.weight(1f)) {
                Text("NOW PLAYING", fontSize = 15.sp, letterSpacing = 2.5.sp, fontWeight = FontWeight.SemiBold, color = TvPalette.Pink)
                Spacer(Modifier.height(12.dp))
                Text(
                    Titles.pretty(ui.item?.title ?: ""),
                    fontSize = 46.sp,
                    fontWeight = FontWeight.Bold,
                    color = TvPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 52.sp,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    listOfNotNull(if (ui.count > 1) "Track ${ui.index + 1} of ${ui.count}" else null, "from your phone").joinToString("  ·  "),
                    fontSize = 20.sp,
                    color = TvPalette.TextSecondary,
                )
                Spacer(Modifier.height(40.dp))
                ui.warning?.let { Warning(it); Spacer(Modifier.height(16.dp)) }
                ui.scrubMs?.let { ScrubTarget(it, it - ui.positionMs); Spacer(Modifier.height(16.dp)) }
                ui.menuRow?.let { PlaybackMenu(ui, it); Spacer(Modifier.height(20.dp)) }
                ProgressBar(ui.scrubMs ?: ui.positionMs, ui.durationMs)
                Spacer(Modifier.height(12.dp))
                Row {
                    Text(fmt(ui.positionMs), fontSize = 18.sp, color = TvPalette.TextSecondary, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.weight(1f))
                    Text(fmt(ui.durationMs), fontSize = 18.sp, color = TvPalette.TextSecondary, fontFamily = FontFamily.Monospace)
                }
                Spacer(Modifier.height(32.dp))
                Row {
                    Hint("OK", if (ui.isPlaying) "pause" else "play")
                    Spacer(Modifier.width(24.dp))
                    Hint("◀ ▶", "skip")
                    Spacer(Modifier.width(24.dp))
                    Hint("▼", "speed")
                }
            }
        }
        if (ui.state == ReceiverState.LOADING || ui.isBuffering) {
            Box(Modifier.align(Alignment.TopEnd).padding(horizontal = SafeH, vertical = SafeV)) { Spinner(36.dp) }
        }
    }
}

@Composable
private fun SpinningDisc(spinning: Boolean, size: Dp) {
    val t = rememberInfiniteTransition(label = "disc")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "angle")
    var frozen by remember { mutableStateOf(0f) }
    if (spinning) frozen = angle
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        // Glow
        Box(Modifier.size(size).clip(CircleShape).background(Brush.radialGradient(listOf(TvPalette.Violet.copy(alpha = 0.45f), Color.Transparent))))
        Canvas(Modifier.size(size * 0.86f).rotate(frozen)) {
            val r = this.size.minDimension / 2
            drawCircle(Brush.sweepGradient(listOf(Color(0xFF1B1530), Color(0xFF2B2050), Color(0xFF1B1530), Color(0xFF30205A), Color(0xFF1B1530))), r)
            for (i in 1..9) {
                drawCircle(Color.White.copy(alpha = 0.05f), r * (0.42f + i * 0.06f), style = Stroke(1.5f))
            }
            drawCircle(TvPalette.Pink.copy(alpha = 0.55f), r * 0.98f, style = Stroke(3f))
        }
        Box(
            Modifier.size(size * 0.34f).clip(CircleShape).background(Brush.linearGradient(listOf(TvPalette.Pink, TvPalette.Violet))),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.15f)) }
    }
}

// =====================================================================================
// Photos
// =====================================================================================

@Composable
fun PhotoScreen(ui: TvUiState, onShown: (String) -> Unit, onFailed: (String, String?) -> Unit) {
    val url = ui.item?.url ?: return
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val transition = ui.slideshow.transition
        AnimatedContent(
            targetState = url,
            transitionSpec = {
                when (transition) {
                    SlideTransition.CROSSFADE -> fadeIn(tween(800)) togetherWith fadeOut(tween(800))
                    SlideTransition.SLIDE -> (slideInHorizontally(tween(700)) { it } + fadeIn(tween(700))) togetherWith
                        (slideOutHorizontally(tween(700)) { -it } + fadeOut(tween(700)))
                    SlideTransition.ZOOM -> (scaleIn(tween(800), initialScale = 1.15f) + fadeIn(tween(800))) togetherWith
                        (scaleOut(tween(800), targetScale = 0.92f) + fadeOut(tween(800)))
                }
            },
            label = "photo",
        ) { current ->
            // A new attempt number re-requests the photo after a network hiccup.
            key(ui.imageAttempt) {
                Box(Modifier.fillMaxSize()) {
                    // Dimmed, cropped copy fills the letterbox bars with the photo's own colours.
                    AsyncImage(
                        model = current,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().alpha(0.28f),
                    )
                    AsyncImage(
                        model = current,
                        contentDescription = ui.item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().kenBurns(
                            key = current,
                            enabled = ui.slideshow.kenBurns && ui.state != ReceiverState.PAUSED,
                            durationMs = ui.slideDurationMs + 1_500,
                        ),
                        onSuccess = { onShown(current) },
                        onError = { onFailed(current, it.result.throwable.message) },
                    )
                }
            }
        }
        ui.musicTitle?.let { title ->
            Row(
                Modifier.align(Alignment.TopEnd).padding(horizontal = SafeH, vertical = SafeV)
                    .clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = TvPalette.Pink, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, fontSize = 15.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 360.dp))
            }
        }
        ui.warning?.let {
            Box(Modifier.align(Alignment.TopCenter).padding(top = SafeV)) { Warning(it) }
        }
        if (ui.state == ReceiverState.LOADING) Box(Modifier.align(Alignment.Center)) { Spinner() }

        AnimatedVisibility(
            visible = ui.overlayVisible || ui.state == ReceiverState.PAUSED || ui.state == ReceiverState.ENDED,
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(500)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))))
                    .padding(start = SafeH, end = SafeH, bottom = SafeV, top = 64.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ui.item.title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        when (ui.state) {
                            ReceiverState.PAUSED -> "Slideshow paused · press OK to continue"
                            ReceiverState.ENDED -> "End of slideshow"
                            else -> "Slideshow · ${ui.slideDurationMs / 1000} s per photo" +
                                if (ui.repeat == com.castlite.protocol.RepeatMode.ALL) " · repeating" else ""
                        },
                        fontSize = 16.sp,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                }
                Hint("◀ ▶", "photo")
                Spacer(Modifier.width(20.dp))
                Hint("OK", "pause")
                Spacer(Modifier.width(28.dp))
                if (ui.count > 1) Counter("${ui.index + 1} / ${ui.count}")
            }
        }
        // Thin progress line showing time until the next photo.
        if (ui.state == ReceiverState.PLAYING && ui.index + 1 < ui.count) {
            SlideTimer(key = ui.index, durationMs = ui.slideDurationMs, modifier = Modifier.align(Alignment.BottomStart))
        }
    }
}

/**
 * Slow "Ken Burns" pan-and-zoom while a photo is on screen. Each photo gets its own
 * direction (from the URL's hash) so a slideshow doesn't feel repetitive.
 */
@Composable
private fun Modifier.kenBurns(key: String, enabled: Boolean, durationMs: Long): Modifier {
    val progress = remember(key) { Animatable(0f) }
    LaunchedEffect(key, enabled) {
        if (enabled) progress.animateTo(1f, tween(((1f - progress.value) * durationMs).toInt().coerceAtLeast(1), easing = LinearEasing))
    }
    val seed = key.hashCode()
    val dx = if (seed and 1 == 0) 1f else -1f
    val dy = if (seed and 2 == 0) 1f else -1f
    return graphicsLayer {
        val p = progress.value
        val scale = 1f + 0.10f * p
        scaleX = scale
        scaleY = scale
        translationX = dx * size.width * 0.03f * p
        translationY = dy * size.height * 0.02f * p
    }
}

@Composable
private fun SlideTimer(key: Int, durationMs: Long, modifier: Modifier) {
    var progress by remember(key) { mutableStateOf(0f) }
    LaunchedEffect(key) {
        val start = System.currentTimeMillis()
        while (progress < 1f) {
            progress = ((System.currentTimeMillis() - start).toFloat() / durationMs).coerceIn(0f, 1f)
            delay(50)
        }
    }
    Box(modifier.fillMaxWidth().height(3.dp)) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(TvPalette.AccentHorizontal))
    }
}

// =====================================================================================
// Errors
// =====================================================================================

@Composable
fun ErrorOverlay(message: String, hasNext: Boolean) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 720.dp).clip(RoundedCornerShape(28.dp)).background(TvPalette.Surface)
                .border(1.dp, TvPalette.Error.copy(alpha = 0.4f), RoundedCornerShape(28.dp))
                .padding(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(TvPalette.Error.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = TvPalette.Error, modifier = Modifier.size(40.dp)) }
            Spacer(Modifier.height(20.dp))
            Text("Can't play this file", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TvPalette.TextPrimary)
            Spacer(Modifier.height(12.dp))
            Text(message, fontSize = 20.sp, color = TvPalette.TextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            Row {
                if (hasNext) {
                    Hint("▶", "next item")
                    Spacer(Modifier.width(28.dp))
                }
                Hint("BACK", "stop")
            }
        }
    }
}

// =====================================================================================
// Shared bits
// =====================================================================================

@Composable
private fun ProgressBar(positionMs: Long, durationMs: Long) {
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(TvPalette.AccentHorizontal))
    }
}

@Composable
private fun Hint(key: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.14f))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) { Text(key, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White) }
        Spacer(Modifier.width(8.dp))
        Text(label, fontSize = 15.sp, color = Color.White.copy(alpha = 0.75f))
    }
}

@Composable
private fun Counter(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }
}

@Composable
private fun Warning(text: String) {
    Row(
        Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x33FFC46B)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = Color(0xFFFFC46B), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, fontSize = 16.sp, color = Color(0xFFFFE2B0))
    }
}

@Composable
internal fun Spinner(size: Dp = 64.dp) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1_000, easing = LinearEasing)), label = "angle")
    Canvas(Modifier.size(size).rotate(angle)) {
        drawArc(
            brush = Brush.sweepGradient(listOf(Color.Transparent, TvPalette.Cyan, TvPalette.Violet)),
            startAngle = 0f, sweepAngle = 300f, useCenter = false,
            style = Stroke(width = size.toPx() / 12f, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
}

internal fun fmt(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s / 60) % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

// =====================================================================================
// Mirroring
// =====================================================================================

/** The phone's screen, scaled to fit. [surface] is a SurfaceView hosting the decoder output. */
@Composable
fun MirrorScreen(state: com.castlite.tv.mirror.MirrorState, surface: @Composable (Modifier) -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        val ratio = if (state.width > 0 && state.height > 0) state.width.toFloat() / state.height else 16f / 9f
        surface(Modifier.fillMaxHeight().aspectRatio(ratio, matchHeightConstraintsFirst = true))
        if (state.width == 0) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spinner()
                Spacer(Modifier.height(16.dp))
                Text("Connecting to your phone's screen…", fontSize = 20.sp, color = TvPalette.TextSecondary)
            }
        }
        var showHint by remember { mutableStateOf(true) }
        LaunchedEffect(state.phone) {
            delay(4_000)
            showHint = false
        }
        AnimatedVisibility(
            visible = showHint,
            enter = fadeIn(), exit = fadeOut(tween(600)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = SafeV),
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.Cast, contentDescription = null, tint = TvPalette.Cyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Mirroring ${state.phone?.let { "from $it" } ?: "your phone"}" + if (state.hasAudio) " · with sound" else "",
                    fontSize = 16.sp, color = Color.White,
                )
                Spacer(Modifier.width(18.dp))
                Hint("BACK", "stop")
            }
        }
    }
}
