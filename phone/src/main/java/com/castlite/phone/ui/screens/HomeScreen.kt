package com.castlite.phone.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ClosedCaptionDisabled
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.vector.ImageVector
import com.castlite.phone.mirror.MirrorUiState
import com.castlite.protocol.RepeatMode as Repeat
import com.castlite.protocol.SlideshowOptions
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castlite.phone.cast.CastDevice
import com.castlite.phone.cast.PlayerState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.AutoAwesome
import com.castlite.phone.cast.CastProtocol
import com.castlite.phone.data.Playlist
import com.castlite.phone.data.WatchEntry
import com.castlite.phone.media.CastMedia
import com.castlite.phone.media.MediaKind
import com.castlite.phone.server.ServerState
import com.castlite.phone.ui.MainUiState
import com.castlite.phone.ui.components.AppCard
import com.castlite.phone.ui.components.EmptyState
import com.castlite.phone.ui.components.ErrorCard
import com.castlite.phone.ui.components.GradientButton
import com.castlite.phone.ui.components.IconDisc
import com.castlite.phone.ui.components.MediaThumbnail
import com.castlite.phone.ui.components.ProtocolBadge
import com.castlite.phone.ui.components.SectionHeader
import com.castlite.phone.ui.components.StatusDot
import com.castlite.phone.ui.components.formatDuration
import com.castlite.phone.ui.components.formatSize
import com.castlite.phone.ui.components.label
import com.castlite.phone.ui.theme.Palette
import com.castlite.phone.ui.theme.color
import com.castlite.updater.UpdateState

/** Callbacks of the home screen, grouped so previews and tests can pass no-ops. */
data class HomeActions(
    /** The phone's videos, photos and music inside CastLite. */
    val openLibrary: () -> Unit = {},
    /** Android's file picker (for Drive, USB sticks, …). */
    val pickMedia: () -> Unit = {},
    val continueWatching: (WatchEntry) -> Unit = {},
    val forgetWatching: (WatchEntry) -> Unit = {},
    val savePlaylist: (String) -> Unit = {},
    val openPlaylist: (Playlist) -> Unit = {},
    val deletePlaylist: (Playlist) -> Unit = {},
    val pickFolder: () -> Unit = {},
    val addLink: (String) -> Unit = {},
    val chooseDevice: () -> Unit = {},
    val cast: (index: Int) -> Unit = {},
    val openPlayer: () -> Unit = {},
    val openServer: () -> Unit = {},
    val openExtras: () -> Unit = {},
    val remove: (CastMedia) -> Unit = {},
    val move: (CastMedia, Int) -> Unit = { _, _ -> },
    val clear: () -> Unit = {},
    val shuffle: () -> Unit = {},
    val cycleRepeat: () -> Unit = {},
    val setSlideshow: (SlideshowOptions) -> Unit = {},
    val pickSubtitle: (CastMedia) -> Unit = {},
    val removeSubtitle: (CastMedia) -> Unit = {},
    val togglePlayPause: () -> Unit = {},
    val allowBackground: () -> Unit = {},
    val dismissBackgroundPrompt: () -> Unit = {},
    val installUpdate: () -> Unit = {},
    val allowUpdates: () -> Unit = {},
    val mirror: () -> Unit = {},
    val stopMirror: () -> Unit = {},
    val wakeTv: () -> Unit = {},
    val answerResume: (Boolean) -> Unit = {},
    val dismissResume: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(state: MainUiState, actions: HomeActions) {
    val session = state.session
    var addMenu by remember { mutableStateOf(false) }
    var linkDialog by remember { mutableStateOf(false) }
    var slideshowDialog by remember { mutableStateOf(false) }
    var playlistsDialog by remember { mutableStateOf(false) }
    var saveDialog by remember { mutableStateOf(false) }
    val hasPhotos = state.media.any { it.kind == MediaKind.IMAGE }

    Box(Modifier.fillMaxSize().background(Palette.Background)) {
        // Soft coloured glow at the top of the screen.
        Box(
            Modifier.fillMaxWidth().height(320.dp).background(
                Brush.radialGradient(
                    listOf(Palette.Violet.copy(alpha = 0.22f), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(900f, -100f),
                    radius = 1100f,
                ),
            ),
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state, actions.openServer) }

            if (!state.lan.isConnected) {
                item { ErrorCard("Not connected to Wi-Fi. Join the same network as your TV.", icon = Icons.Filled.WifiOff) }
            }
            (state.server as? ServerState.Failed)?.let { item { ErrorCard(it.message) } }

            updateBannerFor(state)?.let { banner ->
                item { UpdateBanner(banner, actions) }
            }

            item { DeviceCard(state, actions) }

            (state.mirror as? MirrorUiState.Active)?.let { m -> item { MirrorBanner("Mirroring to ${m.tv}" + if (m.withAudio) " · with sound" else "", actions.stopMirror) } }
            (state.mirror as? MirrorUiState.Starting)?.let { m -> item { MirrorBanner("Connecting to ${m.tv}…", actions.stopMirror) } }

            if (state.showBackgroundPrompt) {
                item { BackgroundPrompt(state.power.backgroundRestricted, actions.allowBackground, actions.dismissBackgroundPrompt) }
            }

            val watching = state.watching.filterNot { it.media.contentUri == session?.current?.contentUri }
            if (watching.isNotEmpty()) {
                item {
                    ContinueWatching(
                        watching,
                        onPlay = { if (state.selectedDevice == null) actions.chooseDevice() else actions.continueWatching(it) },
                        onForget = actions.forgetWatching,
                    )
                }
            }

            item {
                SectionHeader(if (state.media.isEmpty()) "Queue" else "Queue · ${state.media.size}") {
                    if (state.media.isNotEmpty()) {
                        if (hasPhotos) {
                            SmallChip(Icons.Filled.Slideshow, "${state.slideshow.durationMs / 1000}s") { slideshowDialog = true }
                            Spacer(Modifier.width(6.dp))
                        }
                        IconButton(onClick = actions.cycleRepeat) {
                            Icon(
                                if (state.repeat == Repeat.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                                contentDescription = "Repeat: ${state.repeat.name.lowercase()}",
                                tint = if (state.repeat == Repeat.OFF) Palette.TextTertiary else Palette.Cyan,
                            )
                        }
                        if (state.media.size > 1) {
                            IconButton(onClick = actions.shuffle) {
                                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = Palette.TextSecondary)
                            }
                        }
                        Box {
                            IconButton(onClick = { addMenu = true }) {
                                Icon(Icons.Filled.Add, contentDescription = "Add", tint = Palette.Cyan)
                            }
                            AddMenu(
                                addMenu, onDismiss = { addMenu = false }, onLibrary = actions.openLibrary, onFiles = actions.pickMedia, onFolder = actions.pickFolder,
                                onLink = { linkDialog = true }, onPlaylists = { playlistsDialog = true }, onSavePlaylist = { saveDialog = true },
                            )
                        }
                    }
                }
            }

            state.busy?.let { text ->
                item {
                    Column {
                        LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)), color = Palette.Cyan, trackColor = Palette.SurfaceHighest)
                        Spacer(Modifier.height(6.dp))
                        Text(text, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
                    }
                }
            }

            if (state.media.isEmpty()) {
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        EmptyState(
                            icon = Icons.Filled.VideoLibrary,
                            title = "Pick something to cast",
                            body = "Videos, photos and music from your phone, a whole folder, or a web link. You can also share files to CastLite from any app.",
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            GradientButton("Browse my phone", actions.openLibrary, icon = Icons.Filled.VideoLibrary)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SmallChip(Icons.Filled.FileOpen, "Files", onClick = actions.pickMedia)
                                SmallChip(Icons.Filled.Folder, "Folder", onClick = actions.pickFolder)
                                SmallChip(Icons.Filled.Link, "Web link") { linkDialog = true }
                                if (state.playlists.isNotEmpty()) SmallChip(Icons.AutoMirrored.Filled.PlaylistPlay, "Playlists") { playlistsDialog = true }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(state.media, key = { _, m -> m.id }) { index, item ->
                    val isCurrent = session != null && session.current?.id == item.id
                    QueueRow(
                        item = item,
                        isCurrent = isCurrent,
                        isPlaying = isCurrent && session?.status?.state == PlayerState.PLAYING,
                        isFirst = index == 0,
                        isLast = index == state.media.lastIndex,
                        warning = state.compatibility(item).summary,
                        onClick = { if (state.selectedDevice == null) actions.chooseDevice() else actions.cast(index) },
                        onRemove = { actions.remove(item) },
                        onMove = { actions.move(item, it) },
                        onAddSubtitle = { actions.pickSubtitle(item) },
                        onRemoveSubtitle = { actions.removeSubtitle(item) },
                    )
                }
                item {
                    Text(
                        "Tap an item to start casting from it",
                        style = MaterialTheme.typography.bodySmall,
                        color = Palette.TextTertiary,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }

        // Bottom: mini player while casting, otherwise the main "Cast" button.
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.Background, Palette.Background)))
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp),
        ) {
            when {
                session != null -> MiniPlayer(state, actions.openPlayer, actions.togglePlayPause)
                state.media.isNotEmpty() -> GradientButton(
                    text = if (state.selectedDevice == null) "Choose a TV to cast to" else "Cast ${countLabel(state.media)} to ${state.selectedDevice.name}" +
                        if (state.extraDevices.isNotEmpty()) " + ${state.extraDevices.size}" else "",
                    onClick = { if (state.selectedDevice == null) actions.chooseDevice() else actions.cast(0) },
                    icon = Icons.Filled.Cast,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (linkDialog) LinkDialog(onAdd = { actions.addLink(it); linkDialog = false }, onDismiss = { linkDialog = false })
    if (slideshowDialog) SlideshowDialog(state.slideshow, onChange = actions.setSlideshow, onDismiss = { slideshowDialog = false })
    if (playlistsDialog) {
        PlaylistsDialog(state.playlists, onOpen = { actions.openPlaylist(it); playlistsDialog = false }, onDelete = actions.deletePlaylist, onDismiss = { playlistsDialog = false })
    }
    if (saveDialog) SavePlaylistDialog(state.media.size, onSave = { actions.savePlaylist(it); saveDialog = false }, onDismiss = { saveDialog = false })
    state.resumePrompt?.let { ResumeDialog(it, actions.answerResume, actions.dismissResume) }
}

private fun countLabel(media: List<CastMedia>) = if (media.size == 1) "1 item" else "${media.size} items"

@Composable
private fun Header(state: MainUiState, onOpenServer: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Palette.Accent),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Cast, contentDescription = null, tint = Color(0xFF0A0D14), modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("CastLite", style = MaterialTheme.typography.headlineSmall, color = Palette.TextPrimary)
            Text("Your phone, on the big screen", style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
        }
        val running = state.server is ServerState.Running
        val ok = running && state.lan.isConnected
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(Palette.Surface)
                .border(1.dp, Palette.Outline, RoundedCornerShape(50))
                .clickable(onClick = onOpenServer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusDot(if (ok) Palette.Success else if (state.lan.isConnected) Palette.TextTertiary else Palette.Error)
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    !state.lan.isConnected -> "Offline"
                    running -> "Ready"
                    else -> "Idle"
                },
                style = MaterialTheme.typography.labelMedium,
                color = Palette.TextSecondary,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceCard(state: MainUiState, actions: HomeActions) {
    val device = state.selectedDevice
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = actions.chooseDevice,
        border = if (device != null) BorderStroke(1.dp, Brush.linearGradient(listOf(Palette.Cyan.copy(alpha = 0.6f), Palette.Violet.copy(alpha = 0.6f)))) else BorderStroke(1.dp, Palette.Outline),
        color = Palette.Surface,
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(Icons.Filled.Tv, device?.protocol?.color ?: Palette.Violet, size = 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (device != null) "CASTING TO" else "NO TV SELECTED",
                    style = MaterialTheme.typography.labelSmall,
                    color = Palette.TextTertiary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    device?.name?.let { if (state.extraDevices.isEmpty()) it else "$it + ${state.extraDevices.size} more" } ?: "Choose a TV",
                    style = MaterialTheme.typography.titleMedium,
                    color = Palette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                if (device != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProtocolBadge(device.protocol)
                        Spacer(Modifier.width(8.dp))
                        Text(device.details, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text("LG, Samsung, Sony via DLNA, or any Android TV with CastLite", style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Change TV", tint = Palette.TextTertiary)
        }
        if (device != null) {
            Spacer(Modifier.height(12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.mirror is MirrorUiState.Idle) SmallChip(Icons.Filled.ScreenShare, "Mirror screen", onClick = actions.mirror)
                if (device.protocol == CastProtocol.CASTLITE) SmallChip(Icons.Filled.AutoAwesome, "TV extras", onClick = actions.openExtras)
                if (state.selectedMac != null) SmallChip(Icons.Filled.PowerSettingsNew, "Turn on TV", onClick = actions.wakeTv)
            }
        }
    }
}

@Composable
private fun MirrorBanner(text: String, onStop: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), border = BorderStroke(1.dp, Palette.Cyan.copy(alpha = 0.5f))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(Icons.Filled.ScreenShare, Palette.Cyan, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(text, style = MaterialTheme.typography.titleSmall, color = Palette.TextPrimary)
                Text("Everything on this screen shows on the TV", style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
            }
            TextButton(onClick = onStop) { Text("Stop", color = Palette.Error) }
        }
    }
}

/** Small rounded chip with an icon (queue tools, quick actions). */
@Composable
fun SmallChip(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(Palette.Surface)
            .border(1.dp, Palette.Outline, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = Palette.Cyan, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.TextPrimary)
    }
}

@Composable
private fun AddMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onLibrary: () -> Unit,
    onFiles: () -> Unit,
    onFolder: () -> Unit,
    onLink: () -> Unit,
    onPlaylists: () -> Unit,
    onSavePlaylist: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(text = { Text("Browse my phone") }, leadingIcon = { Icon(Icons.Filled.VideoLibrary, null) }, onClick = { onDismiss(); onLibrary() })
        DropdownMenuItem(text = { Text("Files app") }, leadingIcon = { Icon(Icons.Filled.FileOpen, null) }, onClick = { onDismiss(); onFiles() })
        DropdownMenuItem(text = { Text("A whole folder") }, leadingIcon = { Icon(Icons.Filled.Folder, null) }, onClick = { onDismiss(); onFolder() })
        DropdownMenuItem(text = { Text("Web link") }, leadingIcon = { Icon(Icons.Filled.Link, null) }, onClick = { onDismiss(); onLink() })
        DropdownMenuItem(text = { Text("Playlists") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, null) }, onClick = { onDismiss(); onPlaylists() })
        DropdownMenuItem(text = { Text("Save queue as playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }, onClick = { onDismiss(); onSavePlaylist() })
    }
}

/** What the update banner should say, or null when there's nothing to show. */
private data class UpdateBannerInfo(val title: String, val body: String, val progress: Float?, val action: String?, val needsPermission: Boolean)

private fun updateBannerFor(state: MainUiState): UpdateBannerInfo? = when (val u = state.update) {
    is UpdateState.Downloading -> UpdateBannerInfo("Downloading update ${u.version}", "CastLite will update itself when it's ready.", u.progress, null, false)
    is UpdateState.ReadyToInstall -> UpdateBannerInfo(
        "Update ${u.version} is ready",
        if (state.session != null) "It installs automatically when you stop casting." else "Tap Install — CastLite restarts in a few seconds.",
        null, "Install", false,
    )
    is UpdateState.NeedsPermission -> UpdateBannerInfo(
        "Update ${u.version} is ready",
        "Allow CastLite to install updates (once), then come back here.",
        null, "Allow", true,
    )
    is UpdateState.Installing -> UpdateBannerInfo("Installing update ${u.version}…", "CastLite will restart.", -1f, null, false)
    else -> null
}

@Composable
private fun UpdateBanner(info: UpdateBannerInfo, actions: HomeActions) {
    AppCard(
        Modifier.fillMaxWidth(),
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(Palette.Cyan.copy(alpha = 0.6f), Palette.Violet.copy(alpha = 0.6f)))),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(Icons.Filled.SystemUpdate, Palette.Cyan, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(info.title, style = MaterialTheme.typography.titleSmall, color = Palette.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(info.body, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
            }
            if (info.action != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(Palette.AccentHorizontal)
                        .clickable(onClick = if (info.needsPermission) actions.allowUpdates else actions.installUpdate)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) { Text(info.action, style = MaterialTheme.typography.labelLarge, color = Color(0xFF0A0D14)) }
            }
        }
        info.progress?.let { p ->
            Spacer(Modifier.height(12.dp))
            if (p < 0f) {
                LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)), color = Palette.Cyan, trackColor = Palette.SurfaceHighest)
            } else {
                LinearProgressIndicator(
                    progress = { p },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp)),
                    color = Palette.Cyan,
                    trackColor = Palette.SurfaceHighest,
                )
            }
        }
    }
}

/** Asks to exempt CastLite from battery optimization so casting survives a locked phone. */
@Composable
private fun BackgroundPrompt(restricted: Boolean, onAllow: () -> Unit, onDismiss: () -> Unit) {
    AppCard(
        Modifier.fillMaxWidth(),
        color = Palette.Surface,
        border = BorderStroke(1.dp, (if (restricted) Palette.Error else Palette.Warning).copy(alpha = 0.4f)),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconDisc(Icons.Filled.Bedtime, if (restricted) Palette.Error else Palette.Warning, size = 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (restricted) "Background use is blocked" else "Keep casting when your phone locks",
                    style = MaterialTheme.typography.titleSmall,
                    color = Palette.TextPrimary,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (restricted) {
                        "Android will stop CastLite soon after the screen turns off. Open settings → Battery → allow background use."
                    } else {
                        "Allow CastLite to run in the background so long videos don't stop after the screen turns off."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.clip(RoundedCornerShape(50)).background(Palette.AccentHorizontal)
                            .clickable(onClick = onAllow).padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(if (restricted) "Open settings" else "Allow", style = MaterialTheme.typography.labelLarge, color = Color(0xFF0A0D14))
                    }
                    if (!restricted) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Not now",
                            style = MaterialTheme.typography.labelLarge,
                            color = Palette.TextSecondary,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    item: CastMedia,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    warning: String?,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onAddSubtitle: () -> Unit,
    onRemoveSubtitle: () -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        color = if (isCurrent) Palette.SurfaceHigh else Palette.Surface,
        border = BorderStroke(1.dp, if (isCurrent) Palette.Cyan.copy(alpha = 0.5f) else Palette.Outline),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 0.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MediaThumbnail(item, Modifier.size(56.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.displayName,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = Palette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.subtitle != null) {
                        Tag("CC")
                        Spacer(Modifier.width(6.dp))
                    }
                    if (item.isRemote) {
                        Tag("WEB")
                        Spacer(Modifier.width(6.dp))
                    }
                    val parts = buildList {
                        add(item.kind.label())
                        if (item.durationMs > 0) add(formatDuration(item.durationMs))
                        item.info?.takeIf { it.height > 0 }?.let { add("${minOf(it.width, it.height)}p") }
                        if (item.sizeBytes >= 0) add(formatSize(item.sizeBytes))
                    }
                    Text(parts.joinToString("  ·  "), style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary, maxLines = 1)
                }
                if (warning != null) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = Palette.Warning, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("May not play: $warning", style = MaterialTheme.typography.labelSmall, color = Palette.Warning, maxLines = 2)
                    }
                }
            }
            if (isCurrent) Equalizer(animate = isPlaying)
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More", tint = Palette.TextTertiary)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Play from here") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }, onClick = { menu = false; onClick() })
                    if (item.kind == MediaKind.VIDEO && !item.isRemote) {
                        if (item.subtitle == null) {
                            DropdownMenuItem(text = { Text("Add subtitles (.srt/.vtt)") }, leadingIcon = { Icon(Icons.Filled.ClosedCaption, null) }, onClick = { menu = false; onAddSubtitle() })
                        } else {
                            DropdownMenuItem(text = { Text("Remove subtitles") }, leadingIcon = { Icon(Icons.Filled.ClosedCaptionDisabled, null) }, onClick = { menu = false; onRemoveSubtitle() })
                        }
                    }
                    if (!isFirst) DropdownMenuItem(text = { Text("Move up") }, leadingIcon = { Icon(Icons.Filled.ArrowUpward, null) }, onClick = { menu = false; onMove(-1) })
                    if (!isLast) DropdownMenuItem(text = { Text("Move down") }, leadingIcon = { Icon(Icons.Filled.ArrowDownward, null) }, onClick = { menu = false; onMove(1) })
                    DropdownMenuItem(text = { Text("Remove") }, leadingIcon = { Icon(Icons.Filled.DeleteOutline, null) }, onClick = { menu = false; onRemove() })
                }
            }
        }
    }
}

@Composable
private fun Tag(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp)).background(Palette.SurfaceHighest).padding(horizontal = 5.dp, vertical = 1.dp),
    ) { Text(text, style = MaterialTheme.typography.labelSmall, color = Palette.TextSecondary) }
}

/** Three bouncing bars marking the item that's on the TV. */
@Composable
private fun Equalizer(animate: Boolean) {
    val transition = rememberInfiniteTransition(label = "eq")
    val heights = listOf(0, 180, 360).map { delayMs ->
        transition.animateFloat(
            initialValue = 0.3f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(520, delayMillis = delayMs), RepeatMode.Reverse),
            label = "bar$delayMs",
        )
    }
    Row(Modifier.height(18.dp).padding(end = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        heights.forEachIndexed { i, h ->
            val fraction = if (animate) h.value else listOf(0.5f, 0.8f, 0.4f)[i]
            Box(Modifier.width(3.dp).fillMaxHeight(fraction).clip(RoundedCornerShape(2.dp)).background(Palette.Cyan))
        }
    }
}

@Composable
private fun MiniPlayer(state: MainUiState, onOpen: () -> Unit, onToggle: () -> Unit) {
    val session = state.session ?: return
    val media = session.current
    val status = session.status
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable(onClick = onOpen),
        color = Palette.SurfaceHigh,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Palette.OutlineStrong),
        shadowElevation = 12.dp,
    ) {
        Column {
            val progress = if (status.durationMs > 0) (status.positionMs.toFloat() / status.durationMs).coerceIn(0f, 1f) else 0f
            Box(Modifier.fillMaxWidth().height(3.dp).background(Palette.Outline)) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Palette.AccentHorizontal))
            }
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (media != null) MediaThumbnail(media, Modifier.size(48.dp), iconSize = 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(media?.displayName ?: "…", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(if (session.networkProblem != null) Palette.Error else stateColor(status.state), size = 6.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (session.networkProblem != null) "Waiting for Wi-Fi…" else "${stateLabel(status.state)} on ${session.devicesLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Palette.Accent).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (status.state == PlayerState.PLAYING || status.state == PlayerState.LOADING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/pause",
                        tint = Color(0xFF0A0D14),
                    )
                }
            }
        }
    }
}

fun stateLabel(state: PlayerState): String = when (state) {
    PlayerState.IDLE -> "Stopped"
    PlayerState.CONNECTING -> "Connecting"
    PlayerState.LOADING -> "Loading"
    PlayerState.PLAYING -> "Playing"
    PlayerState.PAUSED -> "Paused"
    PlayerState.ENDED -> "Finished"
    PlayerState.ERROR -> "Problem"
}

fun stateColor(state: PlayerState): Color = when (state) {
    PlayerState.PLAYING -> Palette.Success
    PlayerState.LOADING, PlayerState.CONNECTING -> Palette.Warning
    PlayerState.ERROR -> Palette.Error
    else -> Palette.TextTertiary
}
