package com.castlite.phone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castlite.phone.ui.TvExtrasUiState
import com.castlite.phone.ui.components.AppCard
import com.castlite.phone.ui.components.ErrorCard
import com.castlite.phone.ui.components.IconDisc
import com.castlite.phone.ui.theme.Palette
import com.castlite.protocol.WeatherPlace

data class TvExtrasActions(
    val back: () -> Unit = {},
    val retry: () -> Unit = {},
    val setBrowse: (Boolean) -> Unit = {},
    val addPhotos: () -> Unit = {},
    val clearPhotos: () -> Unit = {},
    val setTown: (String) -> Unit = {},
    val setPlace: (WeatherPlace?) -> Unit = {},
    val copy: (String) -> Unit = {},
)

/** Extras of the CastLite TV app: remote browsing, waiting screen, casting from a computer. */
@Composable
fun TvExtrasScreen(state: TvExtrasUiState, actions: TvExtrasActions) {
    Column(
        Modifier.fillMaxSize().background(Palette.Background).statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = actions.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Palette.TextPrimary) }
            Column {
                Text("TV extras", style = MaterialTheme.typography.titleLarge, color = Palette.TextPrimary)
                state.tv?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary) }
            }
        }
        if (state.problem != null) {
            ErrorCard(state.problem, actionLabel = if (state.tv != null) "Try again" else null, onAction = actions.retry)
            return@Column
        }
        if (state.loading) {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Palette.Cyan) }
            return@Column
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Cyan) }

        Extra(Icons.Filled.SettingsRemote, Palette.Cyan, "Pick videos with the TV remote", "Press OK on the TV's waiting screen to see this phone's videos. The phone can stay in your pocket.", trailing = {
            Switch(checked = state.browse, onCheckedChange = actions.setBrowse, colors = SwitchDefaults.colors(checkedTrackColor = Palette.Cyan))
        })

        Extra(Icons.Filled.PhotoLibrary, Palette.Violet, "Your photos on the waiting screen", when (state.ambient.photos) {
            0 -> "Shown full screen with the clock while the TV waits. They're saved on the TV."
            1 -> "1 photo on the TV"
            else -> "${state.ambient.photos} photos on the TV"
        }) {
            if (state.progress != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Palette.Cyan, strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(state.progress, style = MaterialTheme.typography.bodyMedium, color = Palette.TextSecondary)
                }
            } else {
                Row {
                    TextButton(onClick = actions.addPhotos) { Text("Add photos", color = Palette.Cyan) }
                    if (state.ambient.photos > 0) TextButton(onClick = actions.clearPhotos) { Text("Remove all", color = Palette.Error) }
                }
            }
        }

        val place = state.ambient.weather
        Extra(Icons.Filled.WbSunny, Palette.Warning, "Weather", place?.name ?: "Shown next to the clock on the TV.") {
            if (place != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("°C", !place.fahrenheit) { actions.setPlace(place.copy(fahrenheit = false)) }
                    Chip("°F", place.fahrenheit) { actions.setPlace(place.copy(fahrenheit = true)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { actions.setPlace(null) }) { Text("Switch off", color = Palette.Error) }
                }
            }
            OutlinedTextField(
                value = state.town,
                onValueChange = actions.setTown,
                placeholder = { Text(if (place == null) "Your town" else "Another town", color = Palette.TextTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                trailingIcon = if (state.searching) ({ CircularProgressIndicator(Modifier.size(18.dp), color = Palette.Cyan, strokeWidth = 2.dp) }) else null,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Palette.Cyan, unfocusedBorderColor = Palette.Outline, focusedTextColor = Palette.TextPrimary, unfocusedTextColor = Palette.TextPrimary),
                modifier = Modifier.fillMaxWidth(),
            )
            state.places.forEach { p ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { actions.setPlace(p.copy(fahrenheit = place?.fahrenheit ?: false)) }.padding(vertical = 10.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Place, contentDescription = null, tint = Palette.TextTertiary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(p.name, style = MaterialTheme.typography.bodyMedium, color = Palette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text("From open-meteo.com. Only the town is sent.", style = MaterialTheme.typography.bodySmall, color = Palette.TextTertiary)
        }

        state.tv?.let { tv ->
            val address = "http://${tv.host}:${tv.receiverPort}"
            Extra(Icons.Filled.Computer, Palette.Success, "Cast from a computer", "Open this address in a browser on the same network and drop a movie on the page.") {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.SurfaceHigh).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer(Modifier.weight(1f)) { Text(address, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, color = Palette.Cyan) }
                    IconButton(onClick = { actions.copy(address) }) { Icon(Icons.Filled.ContentCopy, contentDescription = "Copy address", tint = Palette.TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun Extra(icon: ImageVector, tint: Color, title: String, body: String, trailing: (@Composable () -> Unit)? = null, content: (@Composable () -> Unit)? = null) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconDisc(icon, tint)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = Palette.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.TextSecondary)
            }
            if (trailing != null) {
                Spacer(Modifier.width(10.dp))
                trailing()
            }
        }
        if (content != null) {
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        }
    }
}
