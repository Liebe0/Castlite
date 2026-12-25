package com.castlite.phone.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.castlite.phone.media.CastMedia
import com.castlite.phone.media.PreviewFrames
import com.castlite.phone.ui.theme.Palette
import kotlinx.coroutines.delay

/** The picture at [positionMs] of [media], with the time on it. Keeps the last picture until the next is ready. */
@Composable
fun SeekPreview(frames: PreviewFrames, media: CastMedia, positionMs: Long) {
    var picture by remember(media.id) { mutableStateOf<Bitmap?>(null) }
    val at = PreviewFrames.snap(positionMs, media.durationMs)
    LaunchedEffect(media.id, at) {
        delay(40) // skip the places a fast finger only passes over
        frames.frame(media, positionMs)?.let { picture = it }
    }
    SeekPreviewCard(picture, positionMs)
}

@Composable
fun SeekPreviewCard(picture: Bitmap?, positionMs: Long) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape).background(Color.Black).border(1.dp, Palette.OutlineStrong, shape),
        contentAlignment = Alignment.Center,
    ) {
        picture?.let { Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize()) }
        Text(
            formatDuration(positionMs),
            style = MaterialTheme.typography.labelLarge,
            color = Color.White,
            modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
