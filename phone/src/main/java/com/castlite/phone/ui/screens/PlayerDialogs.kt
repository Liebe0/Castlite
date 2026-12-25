package com.castlite.phone.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castlite.phone.cast.PlaybackStatus
import com.castlite.phone.cast.SleepTimer
import com.castlite.phone.ui.theme.Palette
import com.castlite.protocol.SubtitleStyle
import com.castlite.protocol.TrackInfo
import com.castlite.protocol.TrackKind
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

fun speedLabel(speed: Float): String = if (speed == 1f) "Normal" else speed.toString().removeSuffix(".0") + "×"

/** "In sync", "0.50 s later", "1.25 s earlier". */
fun delayLabel(ms: Long): String =
    if (ms == 0L) "In sync" else String.format(Locale.US, "%.2f s %s", abs(ms) / 1000f, if (ms > 0) "later" else "earlier")

@Composable
private fun PlayerDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.SurfaceHigh,
        title = { Text(title) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Palette.Cyan) } },
    )
}

/** Audio language, subtitle track, subtitle size and timing. */
@Composable
fun TracksDialog(status: PlaybackStatus, actions: PlayerActions, onDismiss: () -> Unit) =
    PlayerDialog("Audio & subtitles", onDismiss) { TracksPanel(status, actions) }

@Composable
fun TracksPanel(status: PlaybackStatus, actions: PlayerActions) {
    if (status.audioTracks.size > 1) {
        Label("Audio")
        status.audioTracks.forEach { t -> TrackRow(t.label, t.selected) { actions.selectTrack(TrackKind.AUDIO, t) } }
    }
    if (status.subtitleTracks.isNotEmpty()) {
        Label("Subtitles")
        TrackRow("Off", status.subtitleTracks.none { it.selected }) { actions.setSubtitles(false) }
        status.subtitleTracks.forEach { t -> TrackRow(t.label, t.selected) { actions.selectTrack(TrackKind.SUBTITLES, t) } }
    }
    if (status.subtitlesEnabled == true) {
        val style = status.subtitleStyle
        Label("Subtitle size")
        Stepper("${style.sizePercent}%", { actions.setSubtitleStyle(style.copy(sizePercent = style.sizePercent - 10)) }, { actions.setSubtitleStyle(style.copy(sizePercent = style.sizePercent + 10)) }) {
            actions.setSubtitleStyle(style.copy(sizePercent = 100))
        }
        Label("Subtitle timing")
        Text(
            "Subtitles appear too early? Press +. Too late? Press −.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.TextTertiary,
        )
        Stepper(delayLabel(style.delayMs), { actions.setSubtitleStyle(style.copy(delayMs = style.delayMs - 250)) }, { actions.setSubtitleStyle(style.copy(delayMs = style.delayMs + 250)) }) {
            actions.setSubtitleStyle(style.copy(delayMs = 0))
        }
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick, colors = RadioButtonDefaults.colors(selectedColor = Palette.Cyan, unselectedColor = Palette.TextTertiary))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Stepper(value: String, onLess: () -> Unit, onMore: () -> Unit, onReset: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onLess) { Icon(Icons.Filled.Remove, contentDescription = "Less", tint = Palette.Cyan) }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = Palette.TextPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).clickable(onClickLabel = "Reset", onClick = onReset).padding(vertical = 8.dp),
        )
        IconButton(onClick = onMore) { Icon(Icons.Filled.Add, contentDescription = "More", tint = Palette.Cyan) }
    }
}

@Composable
fun SpeedDialog(speed: Float, onSpeed: (Float) -> Unit, onDismiss: () -> Unit) = PlayerDialog("Playback speed", onDismiss) {
    ChipRow(SPEEDS, speed, ::speedLabel, onSpeed)
}

/** [mediaId] is the video playing now, for "when this ends". */
@Composable
fun SleepDialog(timer: SleepTimer?, mediaId: String?, isPhoto: Boolean, nowMs: Long, onTimer: (SleepTimer?) -> Unit, onDismiss: () -> Unit) =
    PlayerDialog("Sleep timer", onDismiss) {
        Text("Stops the TV by itself. Your place in the video is kept.", style = MaterialTheme.typography.bodySmall, color = Palette.TextTertiary)
        if (mediaId != null && !isPhoto) {
            TrackRow("When this video ends", timer is SleepTimer.AfterCurrent) { onTimer(SleepTimer.AfterCurrent(mediaId)) }
        }
        listOf(15, 30, 45, 60, 90).forEach { minutes ->
            TrackRow("In $minutes minutes", false) { onTimer(SleepTimer.At(nowMs + minutes * 60_000L)); onDismiss() }
        }
        if (timer != null) TextButton(onClick = { onTimer(null) }) { Text("Turn off the timer", color = Palette.Error) }
    }

/** When the video will be over: "22:41" or "10:41 PM". */
fun endTime(nowMs: Long, leftMs: Long, speed: Float, is24Hour: Boolean): String =
    SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault()).format(Date(nowMs + (leftMs.coerceAtLeast(0) / speed).toLong()))

/** Short text for the player's sleep chip. */
fun sleepLabel(timer: SleepTimer?, nowMs: Long): String = when (timer) {
    null -> "Sleep"
    is SleepTimer.AfterCurrent -> "Sleep: at the end"
    is SleepTimer.At -> "Sleep: ${((timer.timeMs - nowMs + 59_999) / 60_000).coerceAtLeast(0)} min"
}
