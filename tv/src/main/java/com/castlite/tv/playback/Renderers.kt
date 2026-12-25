package com.castlite.tv.playback

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ForwardingRenderer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput

/** How much later (positive) or earlier (negative) subtitles appear. Read on the playback thread. */
class SubtitleDelay {
    @Volatile var delayMs: Long = 0
}

/**
 * ExoPlayer's standard renderers, except that the subtitle one is told a shifted time, so
 * subtitles that are out of sync with the picture can be corrected while watching. Works
 * for tracks inside the video and for separate .srt/.vtt files.
 */
@OptIn(UnstableApi::class)
class CastLiteRenderers(context: Context, private val delay: SubtitleDelay) : DefaultRenderersFactory(context) {

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val own = ArrayList<Renderer>()
        super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, own)
        own.mapTo(out) { ShiftedTextRenderer(it, delay) }
    }

    private class ShiftedTextRenderer(renderer: Renderer, private val delay: SubtitleDelay) : ForwardingRenderer(renderer) {
        override fun render(positionUs: Long, elapsedRealtimeUs: Long) =
            super.render(positionUs - delay.delayMs * 1_000, elapsedRealtimeUs)
    }
}
