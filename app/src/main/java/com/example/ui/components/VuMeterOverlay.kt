package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.example.model.AudioFrame
import com.example.model.VisualizerConfig
import com.example.model.VisualizerPalette
import com.example.model.VuColorMode
import com.example.model.VuLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private class VuPeakState(size: Int) {
    val peaks = FloatArray(size)
    var leftPeak = 0f
    var rightPeak = 0f
}

@Composable
fun VuMeterOverlay(
    audioFrame: AudioFrame,
    config: VisualizerConfig,
    palette: VisualizerPalette,
    modifier: Modifier = Modifier,
) {
    if (!config.vuEnabled) return

    val peakState = remember { VuPeakState(AudioFrame.BAND_COUNT) }

    LaunchedEffect(audioFrame.timestampMs) {
        val decay = 0.008f + (1f - config.vuPeakDecay) * 0.035f
        for (i in peakState.peaks.indices) {
            val v = audioFrame.bandLevels.getOrElse(i) { 0f }
            peakState.peaks[i] = if (v >= peakState.peaks[i]) v else (peakState.peaks[i] - decay).coerceAtLeast(0f)
        }
        peakState.leftPeak = if (audioFrame.stereoLeft >= peakState.leftPeak) {
            audioFrame.stereoLeft
        } else {
            (peakState.leftPeak - decay).coerceAtLeast(0f)
        }
        peakState.rightPeak = if (audioFrame.stereoRight >= peakState.rightPeak) {
            audioFrame.stereoRight
        } else {
            (peakState.rightPeak - decay).coerceAtLeast(0f)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val segments = config.vuSegments.coerceIn(8, 30)
        val gapPx = config.vuGapDp.dp.toPx()

        when (config.vuLayout) {
            VuLayout.SIDE_RAILS -> {
                val railW = 14.dp.toPx()
                val railH = (size.height * 0.56f).coerceAtLeast(120f)
                val topY = (size.height - railH) * 0.46f
                drawVerticalRail(
                    x = 16.dp.toPx(),
                    topY = topY,
                    width = railW,
                    height = railH,
                    level = audioFrame.stereoLeft,
                    peak = peakState.leftPeak,
                    segments = segments,
                    gapPx = gapPx,
                    config = config,
                    palette = palette,
                    bandNorm = 0.25f,
                )
                drawVerticalRail(
                    x = size.width - 16.dp.toPx() - railW,
                    topY = topY,
                    width = railW,
                    height = railH,
                    level = audioFrame.stereoRight,
                    peak = peakState.rightPeak,
                    segments = segments,
                    gapPx = gapPx,
                    config = config,
                    palette = palette,
                    bandNorm = 0.8f,
                )
            }

            VuLayout.BOTTOM_BARS -> {
                val bandCount = AudioFrame.BAND_COUNT
                val totalW = size.width * 0.82f
                val startX = (size.width - totalW) * 0.5f
                val barGap = 6.dp.toPx()
                val barW = ((totalW - barGap * (bandCount - 1)) / bandCount).coerceAtLeast(6f)
                val maxH = size.height * 0.22f
                val bottomY = size.height * 0.84f

                for (b in 0 until bandCount) {
                    val lvl = audioFrame.bandLevels.getOrElse(b) { 0f }
                    val pk = peakState.peaks[b]
                    drawVerticalRail(
                        x = startX + b * (barW + barGap),
                        topY = bottomY - maxH,
                        width = barW,
                        height = maxH,
                        level = lvl,
                        peak = pk,
                        segments = (segments * 0.75f).toInt().coerceIn(6, 20),
                        gapPx = gapPx * 0.8f,
                        config = config,
                        palette = palette,
                        bandNorm = b.toFloat() / (bandCount - 1).coerceAtLeast(1),
                    )
                }
            }

            VuLayout.DUAL_MIRROR -> {
                val bandCount = AudioFrame.BAND_COUNT
                val totalW = size.width * 0.84f
                val startX = (size.width - totalW) * 0.5f
                val barGap = 6.dp.toPx()
                val barW = ((totalW - barGap * (bandCount - 1)) / bandCount).coerceAtLeast(5f)
                val halfH = size.height * 0.14f
                val cy = size.height * 0.5f
                val segs = (segments / 2).coerceIn(5, 12)
                val segH = ((halfH - gapPx * (segs - 1)) / segs).coerceAtLeast(2f)

                for (b in 0 until bandCount) {
                    val lvl = audioFrame.bandLevels.getOrElse(b) { 0f }
                    val active = (lvl * segs).toInt()
                    val bx = startX + b * (barW + barGap)
                    val bandNorm = b.toFloat() / (bandCount - 1).coerceAtLeast(1)
                    for (s in 0 until segs) {
                        val t = s.toFloat() / (segs - 1).coerceAtLeast(1)
                        val color = ledColor(t, bandNorm, config.vuColorMode, palette)
                        val lit = s < active
                        val c = if (lit) color else color.copy(alpha = 0.08f)
                        val upY = cy - (s + 1) * segH - s * gapPx
                        val dnY = cy + s * (segH + gapPx)
                        drawRoundRect(c, Offset(bx, upY), Size(barW, segH), CornerRadius(3f, 3f))
                        drawRoundRect(c, Offset(bx, dnY), Size(barW, segH), CornerRadius(3f, 3f))
                    }
                }
            }

            VuLayout.CIRCULAR_RING -> {
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val baseR = min(size.width, size.height) * 0.40f
                val bars = 36
                for (i in 0 until bars) {
                    val bandIdx = (i * AudioFrame.BAND_COUNT / bars).coerceIn(0, AudioFrame.BAND_COUNT - 1)
                    val lvl = audioFrame.bandLevels.getOrElse(bandIdx) { 0f }
                    val angle = (i.toFloat() / bars) * 2f * PI.toFloat() - (PI.toFloat() * 0.5f)
                    val len = 6.dp.toPx() + lvl * 28.dp.toPx()
                    val start = Offset(cx + cos(angle) * baseR, cy + sin(angle) * baseR)
                    val end = Offset(cx + cos(angle) * (baseR + len), cy + sin(angle) * (baseR + len))
                    val c = ledColor(lvl, i.toFloat() / bars, config.vuColorMode, palette)
                    if (config.vuGlow > 0.1f) {
                        drawLine(c.copy(alpha = 0.30f * config.vuGlow), start, end, strokeWidth = 10.dp.toPx())
                    }
                    drawLine(c, start, end, strokeWidth = 4.dp.toPx())
                }
            }

            VuLayout.HORIZONTAL -> {
                val rackW = size.width * 0.80f
                val startX = (size.width - rackW) * 0.5f
                val barH = 11.dp.toPx()
                val segW = ((rackW - gapPx * (segments - 1)) / segments).coerceAtLeast(3f)
                val yLeft = size.height * 0.78f
                val yRight = yLeft + barH + 8.dp.toPx()
                drawHorizontalRack(startX, yLeft, segW, barH, gapPx, segments, audioFrame.stereoLeft, peakState.leftPeak, config, palette)
                drawHorizontalRack(startX, yRight, segW, barH, gapPx, segments, audioFrame.stereoRight, peakState.rightPeak, config, palette)
            }
        }
    }
}

private fun DrawScope.drawVerticalRail(
    x: Float,
    topY: Float,
    width: Float,
    height: Float,
    level: Float,
    peak: Float,
    segments: Int,
    gapPx: Float,
    config: VisualizerConfig,
    palette: VisualizerPalette,
    bandNorm: Float,
) {
    val segH = ((height - gapPx * (segments - 1)) / segments).coerceAtLeast(2f)
    val litCount = (level.coerceIn(0f, 1f) * segments).toInt()
    val peakIdx = if (config.vuPeakHold) ((peak.coerceIn(0f, 1f) * segments).toInt() - 1).coerceIn(-1, segments - 1) else -1

    for (s in 0 until segments) {
        val segNorm = s.toFloat() / (segments - 1).coerceAtLeast(1)
        val y = topY + height - (s + 1) * segH - s * gapPx
        val baseColor = ledColor(segNorm, bandNorm, config.vuColorMode, palette)
        val isLit = s < litCount || s == peakIdx
        if (isLit && config.vuGlow > 0.1f) {
            drawRoundRect(
                color = baseColor.copy(alpha = 0.28f * config.vuGlow),
                topLeft = Offset(x - 3f, y - 2f),
                size = Size(width + 6f, segH + 4f),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
        drawRoundRect(
            color = if (isLit) baseColor else baseColor.copy(alpha = 0.10f),
            topLeft = Offset(x, y),
            size = Size(width, segH),
            cornerRadius = CornerRadius(4f, 4f),
        )
    }
}

private fun DrawScope.drawHorizontalRack(
    startX: Float,
    y: Float,
    segW: Float,
    height: Float,
    gapPx: Float,
    segments: Int,
    level: Float,
    peak: Float,
    config: VisualizerConfig,
    palette: VisualizerPalette,
) {
    val litCount = (level.coerceIn(0f, 1f) * segments).toInt()
    val peakIdx = if (config.vuPeakHold) ((peak.coerceIn(0f, 1f) * segments).toInt() - 1).coerceIn(-1, segments - 1) else -1

    for (s in 0 until segments) {
        val norm = s.toFloat() / (segments - 1).coerceAtLeast(1)
        val x = startX + s * (segW + gapPx)
        val color = ledColor(norm, norm, config.vuColorMode, palette)
        val isLit = s < litCount || s == peakIdx
        drawRoundRect(
            color = if (isLit) color else color.copy(alpha = 0.10f),
            topLeft = Offset(x, y),
            size = Size(segW, height),
            cornerRadius = CornerRadius(4f, 4f),
        )
    }
}

private fun ledColor(
    heightNorm: Float,
    bandNorm: Float,
    mode: VuColorMode,
    palette: VisualizerPalette,
): Color = when (mode) {
    VuColorMode.FOLLOW_PALETTE -> palette.sample(heightNorm)
    VuColorMode.FREQUENCY_SPECTRUM -> palette.sample(bandNorm)
    VuColorMode.CLASSIC_DB -> when {
        heightNorm < 0.58f -> Color(0xFF00E676)
        heightNorm < 0.82f -> Color(0xFFFFD600)
        else -> Color(0xFFFF1744)
    }
}
