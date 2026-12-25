package com.castlite.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.castlite.tv.playback.MenuRow
import com.castlite.tv.playback.TvUiState
import java.util.Locale
import kotlin.math.abs

/** "▶▶ 45:10  +2:30" while ◀ ▶ is held on the remote. */
@Composable
fun ScrubTarget(targetMs: Long, deltaMs: Long) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(if (deltaMs >= 0) "▶▶" else "◀◀", fontSize = 26.sp, color = TvPalette.Cyan)
        Spacer(Modifier.width(16.dp))
        Text(fmt(targetMs), fontSize = 40.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(Modifier.width(16.dp))
        Text((if (deltaMs >= 0) "+" else "−") + fmt(abs(deltaMs)), fontSize = 24.sp, color = Color.White.copy(alpha = 0.7f))
    }
}

/** Audio language, subtitles, their size and timing, and speed: ▲▼ picks a row, ◀▶ changes it. */
@Composable
fun PlaybackMenu(ui: TvUiState, selected: MenuRow) {
    Column(
        Modifier.widthIn(max = 620.dp).clip(RoundedCornerShape(24.dp))
            .background(TvPalette.Surface.copy(alpha = 0.92f))
            .border(1.dp, TvPalette.Outline, RoundedCornerShape(24.dp))
            .padding(14.dp),
    ) {
        if (ui.audioTracks.size > 1) MenuLine("Audio", ui.audioTracks.firstOrNull { it.selected }?.label ?: "Automatic", selected == MenuRow.AUDIO)
        if (ui.subtitleTracks.isNotEmpty()) MenuLine("Subtitles", ui.subtitleTracks.firstOrNull { it.selected }?.label ?: "Off", selected == MenuRow.SUBTITLES)
        if (ui.subtitlesEnabled == true) {
            MenuLine("Subtitle size", "${ui.subtitleStyle.sizePercent}%", selected == MenuRow.SUBTITLE_SIZE)
            MenuLine("Subtitle timing", delayLabel(ui.subtitleStyle.delayMs), selected == MenuRow.SUBTITLE_TIMING)
        }
        MenuLine("Speed", speedLabel(ui.speed), selected == MenuRow.SPEED)
        Spacer(Modifier.height(6.dp))
        Text("▲▼ choose  ·  ◀▶ change  ·  BACK close", fontSize = 14.sp, color = TvPalette.TextTertiary, modifier = Modifier.padding(horizontal = 14.dp))
    }
}

@Composable
private fun MenuLine(name: String, value: String, selected: Boolean) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (selected) TvPalette.Cyan.copy(alpha = 0.18f) else Color.Transparent)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, fontSize = 19.sp, color = if (selected) Color.White else TvPalette.TextSecondary, modifier = Modifier.width(180.dp))
        Text("◀", fontSize = 16.sp, color = if (selected) TvPalette.Cyan else Color.Transparent)
        Text(
            value,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else TvPalette.TextPrimary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Text("▶", fontSize = 16.sp, color = if (selected) TvPalette.Cyan else Color.Transparent)
    }
}

private fun delayLabel(ms: Long): String = when {
    ms == 0L -> "In sync"
    else -> String.format(Locale.US, "%.2f s %s", abs(ms) / 1000f, if (ms > 0) "later" else "earlier")
}

private fun speedLabel(speed: Float): String = if (speed == 1f) "Normal" else "${speed.toString().removeSuffix(".0")}×"
