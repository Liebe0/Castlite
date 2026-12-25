package com.castlite.phone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castlite.phone.data.Playlist
import com.castlite.phone.data.WatchEntry
import com.castlite.phone.ui.components.IconDisc
import com.castlite.phone.ui.components.MediaThumbnail
import com.castlite.phone.ui.components.SectionHeader
import com.castlite.phone.ui.components.formatDuration
import com.castlite.phone.ui.theme.Palette

/** Cards of videos that were stopped part-way; tapping one carries on from there. */
@Composable
fun ContinueWatching(entries: List<WatchEntry>, onPlay: (WatchEntry) -> Unit, onForget: (WatchEntry) -> Unit) {
    Column {
        SectionHeader("Continue watching")
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(entries, key = { it.media.contentUri }) { e ->
                Column(Modifier.width(184.dp).clip(RoundedCornerShape(16.dp)).clickable { onPlay(e) }) {
                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                        MediaThumbnail(e.media, Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp), iconSize = 32.dp)
                        IconButton(onClick = { onForget(e) }, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)) {
                            Box(Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove from Continue watching", tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                        }
                        Box(Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.Black.copy(alpha = 0.6f))) {
                            Box(Modifier.fillMaxWidth(e.progress).fillMaxHeight().background(Palette.AccentHorizontal))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(e.media.displayName, style = MaterialTheme.typography.bodyMedium, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
                    Text("${formatDuration(e.durationMs - e.positionMs)} left", style = MaterialTheme.typography.bodySmall, color = Palette.TextTertiary, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
    }
}

@Composable
fun PlaylistsDialog(playlists: List<Playlist>, onOpen: (Playlist) -> Unit, onDelete: (Playlist) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.SurfaceHigh,
        title = { Text("Playlists") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (playlists.isEmpty()) Text("No playlists yet. Fill the queue, then choose Save as playlist.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
                playlists.forEach { p ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onOpen(p) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconDisc(Icons.AutoMirrored.Filled.PlaylistPlay, Palette.Violet, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (p.items.size == 1) "1 item" else "${p.items.size} items", style = MaterialTheme.typography.bodySmall, color = Palette.TextTertiary)
                        }
                        IconButton(onClick = { onDelete(p) }) { Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete ${p.name}", tint = Palette.TextTertiary) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Palette.Cyan) } },
    )
}

@Composable
fun SavePlaylistDialog(count: Int, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Palette.SurfaceHigh,
        title = { Text("Save as playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Keeps these ${if (count == 1) "1 item" else "$count items"} in this order.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
                OutlinedTextField(name, { name = it.take(60) }, singleLine = true, placeholder = { Text("Movie night") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("Save", color = Palette.Cyan) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Palette.TextSecondary) } },
    )
}
