package com.castlite.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.castlite.protocol.PhoneVideo
import com.castlite.protocol.Titles
import com.castlite.tv.browse.BrowseGrid
import com.castlite.tv.browse.BrowseUi

/** The phone's videos on the TV. All keys are handled by PhoneBrowser; this only draws. */
@Composable
fun BrowseScreen(ui: BrowseUi, thumbUrl: (PhoneVideo) -> String?) {
    Box(Modifier.fillMaxSize()) {
        AmbientBackground()
        Column(Modifier.fillMaxSize().padding(top = 32.dp)) {
            Row(Modifier.padding(horizontal = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = TvPalette.Cyan, modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(14.dp))
                Text(ui.phone ?: "Your phone", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = TvPalette.TextPrimary)
                Spacer(Modifier.weight(1f))
                Text("OK play  ·  BACK close", fontSize = 16.sp, color = TvPalette.TextTertiary)
            }
            Spacer(Modifier.height(18.dp))
            Tabs(ui)
            Spacer(Modifier.height(10.dp))
            when {
                ui.error != null -> Centered(ui.error, "Press OK to try again")
                ui.loading && ui.all.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Spinner() }
                ui.videos.isEmpty() -> Centered("No videos on this phone", null)
                else -> Videos(ui, thumbUrl)
            }
        }
    }
}

@Composable
private fun Tabs(ui: BrowseUi) {
    val state = rememberLazyListState()
    LaunchedEffect(ui.tab) { state.animateScrollToItem((ui.tab - 1).coerceAtLeast(0)) }
    LazyRow(state = state, contentPadding = PaddingValues(horizontal = 56.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), userScrollEnabled = false) {
        itemsIndexed(ui.tabs) { i, name ->
            val current = i == ui.tab
            val focused = current && ui.selected < 0
            Text(
                name,
                fontSize = 18.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (focused) Color(0xFF0A0D14) else if (current) TvPalette.Cyan else TvPalette.TextSecondary,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (focused) TvPalette.Cyan else if (current) TvPalette.Cyan.copy(alpha = 0.14f) else TvPalette.Surface.copy(alpha = 0.7f))
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            )
        }
    }
}

@Composable
private fun Videos(ui: BrowseUi, thumbUrl: (PhoneVideo) -> String?) {
    val grid = rememberLazyGridState()
    LaunchedEffect(ui.selected, ui.tab) {
        val row = ui.selected.coerceAtLeast(0) / BrowseGrid.COLUMNS
        grid.animateScrollToItem((row - 1).coerceAtLeast(0) * BrowseGrid.COLUMNS)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(BrowseGrid.COLUMNS),
        state = grid,
        userScrollEnabled = false,
        contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 12.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        itemsIndexed(ui.videos, key = { _, v -> v.id }) { i, video -> VideoTile(video, i == ui.selected, ui.starting == video.id, thumbUrl(video)) }
    }
}

@Composable
private fun VideoTile(video: PhoneVideo, focused: Boolean, starting: Boolean, thumb: String?) {
    val shape = RoundedCornerShape(18.dp)
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF2B5876), Color(0xFF4E4376))))
                .border(if (focused) 4.dp else 1.dp, if (focused) TvPalette.Cyan else TvPalette.Outline, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Movie, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(36.dp))
            if (thumb != null) AsyncImage(thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().padding(if (focused) 4.dp else 0.dp).clip(shape))
            if (video.durationMs > 0) {
                Text(
                    fmt(video.durationMs),
                    fontSize = 14.sp,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (video.resumeMs > 0 && video.durationMs > 0) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.6f))) {
                    Box(Modifier.fillMaxWidth((video.resumeMs.toFloat() / video.durationMs).coerceIn(0f, 1f)).fillMaxHeight().background(TvPalette.Cyan))
                }
            }
            if (starting) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.Center) { Spinner(40.dp) }
        }
        Spacer(Modifier.height(8.dp))
        Text(Titles.pretty(video.name), fontSize = 17.sp, color = if (focused) Color.White else TvPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Centered(text: String, hint: String?) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, fontSize = 26.sp, color = TvPalette.TextPrimary)
        if (hint != null) {
            Spacer(Modifier.height(10.dp))
            Text(hint, fontSize = 18.sp, color = TvPalette.TextTertiary)
        }
    }
}
