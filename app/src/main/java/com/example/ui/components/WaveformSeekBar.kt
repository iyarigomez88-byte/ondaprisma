package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.model.VisualizerPalette

@Composable
fun WaveformSeekBar(
    waveform: List<Float>,
    progress: Float,
    palette: VisualizerPalette,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bars = if (waveform.isNotEmpty()) waveform else List(64) { 0.35f }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val latestOnSeek by rememberUpdatedState(onSeekFraction)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    if (size.width > 0) {
                        val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        latestOnSeek(frac)
                    }
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    if (size.width > 0) {
                        change.consume()
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        latestOnSeek(frac)
                    }
                }
            }
    ) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val count = bars.size
        val gap = 3.dp.toPx()
        val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
        val centerY = size.height * 0.5f

        for (i in 0 until count) {
            val t = i.toFloat() / (count - 1).coerceAtLeast(1)
            val amp = bars[i].coerceIn(0.10f, 1f)
            val barH = (amp * size.height * 0.86f).coerceAtLeast(6.dp.toPx())
            val x = i * (barW + gap)
            val y = centerY - barH * 0.5f
            val isPlayed = t <= clampedProgress
            val color = if (isPlayed) {
                palette.sample(t)
            } else {
                Color.White.copy(alpha = 0.20f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW * 0.5f, barW * 0.5f),
            )
        }

        // Playhead glow cursor
        val cursorX = size.width * clampedProgress
        drawLine(
            color = palette.primaryAccent.copy(alpha = 0.45f),
            start = Offset(cursorX, 2.dp.toPx()),
            end = Offset(cursorX, size.height - 2.dp.toPx()),
            strokeWidth = 6.dp.toPx(),
        )
        drawLine(
            color = Color.White,
            start = Offset(cursorX, 2.dp.toPx()),
            end = Offset(cursorX, size.height - 2.dp.toPx()),
            strokeWidth = 2.dp.toPx(),
        )
    }
}
