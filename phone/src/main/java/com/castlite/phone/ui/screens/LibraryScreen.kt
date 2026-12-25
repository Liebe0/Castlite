package com.castlite.phone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castlite.phone.media.LibraryAccess
import com.castlite.phone.media.LibraryItem
import com.castlite.phone.media.MediaKind
import com.castlite.phone.ui.LibraryUiState
import com.castlite.phone.ui.components.EmptyState
import com.castlite.phone.ui.components.GradientButton
import com.castlite.phone.ui.components.KindThumbnail
import com.castlite.phone.ui.components.formatDuration
import com.castlite.phone.ui.theme.Palette
import com.castlite.protocol.Titles

data class LibraryActions(
    val back: () -> Unit = {},
    val askPermission: () -> Unit = {},
    val showKind: (MediaKind) -> Unit = {},
    val showFolder: (String?) -> Unit = {},
    val search: (String) -> Unit = {},
    val toggle: (LibraryItem) -> Unit = {},
    val clearSelection: () -> Unit = {},
    val addToQueue: (List<LibraryItem>) -> Unit = {},
    val castNow: (List<LibraryItem>) -> Unit = {},
)

/** The phone's own videos, photos and music: tabs, folders, search, tap to select. */
@Composable
fun LibraryScreen(state: LibraryUiState, actions: LibraryActions) {
    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Palette.TextPrimary) }
                Text("Your phone", style = MaterialTheme.typography.titleLarge, color = Palette.TextPrimary, modifier = Modifier.weight(1f))
                if (state.selected.isNotEmpty()) TextButton(onClick = actions.clearSelection) { Text("Clear ${state.selected.size}", color = Palette.Cyan) }
            }
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(MediaKind.VIDEO to "Videos", MediaKind.IMAGE to "Photos", MediaKind.AUDIO to "Music").forEach { (kind, label) ->
                    Chip(label, state.kind == kind) { actions.showKind(kind) }
                }
            }
            when {
                state.access == LibraryAccess.NONE && !state.loading -> PermissionNeeded(actions.askPermission)
                else -> LibraryContent(state, actions)
            }
        }
        if (state.selected.isNotEmpty()) {
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.Background, Palette.Background)))
                    .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(onClick = { actions.addToQueue(state.selected) }, modifier = Modifier.height(54.dp)) { Text("Add to queue", color = Palette.TextPrimary) }
                GradientButton("Cast ${state.selected.size}", { actions.castNow(state.selected) }, icon = Icons.Filled.Cast, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LibraryContent(state: LibraryUiState, actions: LibraryActions) {
    Column {
        OutlinedTextField(
            value = state.query,
            onValueChange = actions.search,
            placeholder = { Text("Search", color = Palette.TextTertiary) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Palette.TextTertiary) },
            trailingIcon = if (state.query.isEmpty()) null else ({
                IconButton(onClick = { actions.search("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Palette.TextTertiary) }
            }),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Cyan, unfocusedBorderColor = Palette.Outline, focusedTextColor = Palette.TextPrimary, unfocusedTextColor = Palette.TextPrimary),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )
        if (state.folders.size > 1) {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("All · ${state.items.size}", state.folder == null) { actions.showFolder(null) } }
                items(state.folders, key = { it.name }) { f -> Chip("${f.name} · ${f.count}", state.folder == f.name) { actions.showFolder(f.name) } }
            }
        }
        if (state.access == LibraryAccess.SELECTED) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("You're sharing only some files with CastLite.", style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, modifier = Modifier.weight(1f))
                TextButton(onClick = actions.askPermission) { Text("Change", color = Palette.Cyan) }
            }
        }
        if (state.shown.isEmpty() && !state.loading) {
            EmptyState(
                icon = Icons.Filled.FolderOff,
                title = if (state.query.isEmpty()) "Nothing here" else "No match for \"${state.query}\"",
                body = if (state.query.isEmpty()) "CastLite found no files of this kind on your phone." else "Try fewer letters, or another tab.",
                modifier = Modifier.fillMaxWidth(),
            )
            return
        }
        val wide = state.kind == MediaKind.VIDEO
        LazyVerticalGrid(
            columns = GridCells.Adaptive(if (wide) 156.dp else 104.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 130.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(state.shown, key = { it.key }) { item ->
                LibraryTile(item, number = state.selected.indexOfFirst { it.key == item.key } + 1, wide = wide) { actions.toggle(item) }
            }
        }
    }
}

/** [number] is the position in the selection, or 0 when not selected. */
@Composable
private fun LibraryTile(item: LibraryItem, number: Int, wide: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val selected = number > 0
    Column(Modifier.clip(shape).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (wide) 16f / 9f else 1f).border(if (selected) 2.dp else 0.dp, if (selected) Palette.Cyan else Color.Transparent, shape)) {
            KindThumbnail(item.kind, item.uri, Modifier.fillMaxSize(), shape = shape, iconSize = 28.dp)
            if (item.durationMs > 0) {
                Text(
                    formatDuration(item.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(24.dp).clip(CircleShape)
                    .background(if (selected) Palette.Cyan else Color.Black.copy(alpha = 0.35f)).border(1.5.dp, Color.White.copy(alpha = if (selected) 0f else 0.8f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Text("$number", style = MaterialTheme.typography.labelSmall, color = Color(0xFF0A0D14))
            }
        }
        if (item.kind != MediaKind.IMAGE) {
            Spacer(Modifier.height(6.dp))
            Text(Titles.pretty(item.name), style = MaterialTheme.typography.bodySmall, color = Palette.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp))
        }
    }
}

@Composable
private fun PermissionNeeded(onAsk: () -> Unit) {
    EmptyState(
        icon = Icons.Filled.PhotoLibrary,
        title = "See your videos here",
        body = "Allow CastLite to see your videos, photos and music. Nothing leaves your phone except what you play on your TV.",
        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
    ) { GradientButton("Allow", onAsk, icon = Icons.Filled.Check) }
}

@Composable
internal fun Chip(text: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = selected,
    onClick = onClick,
    label = { Text(text, maxLines = 1) },
    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Palette.Cyan.copy(alpha = 0.2f), selectedLabelColor = Palette.Cyan),
)
