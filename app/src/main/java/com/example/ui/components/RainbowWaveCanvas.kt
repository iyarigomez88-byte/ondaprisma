package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.model.AudioFrame
import com.example.model.BackgroundStyle
import com.example.model.VisualizerConfig
import com.example.model.VisualizerPalette
import com.example.model.WaveShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private class WaveTrailBuffer(private val maxHistory: Int = 10) {
    val history = ArrayDeque<FloatArray>(maxHistory)
    var angleRad: Float = 0f
    var colorPhase: Float = 0f

    fun push(samples: FloatArray) {
        if (history.size >= maxHistory) history.removeFirst()
        history.addLast(samples.copyOf())
    }
}

@Composable
fun RainbowWaveCanvas(
    audioFrame: AudioFrame,
    config: VisualizerConfig,
    palette: VisualizerPalette,
    modifier: Modifier = Modifier,
    ambientDimAlpha: Float = 0f,
    forceRotationPhase: Float? = null,
) {
    val trailBuffer = remember { WaveTrailBuffer(maxHistory = 10) }
    val isActiveSignal = audioFrame.amplitudeRms > 0.005f

    LaunchedEffect(audioFrame.timestampMs) {
        if (isActiveSignal) {
            trailBuffer.push(audioFrame.samples)
            if (forceRotationPhase == null) {
                trailBuffer.angleRad += config.rotationSpeed * 0.025f
            }
            trailBuffer.colorPhase = (trailBuffer.colorPhase + 0.008f) % 1f
        } else if (trailBuffer.history.isNotEmpty()) {
            trailBuffer.history.clear()
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val cx = w * 0.5f
        val cy = h * 0.5f
        val minDim = min(w, h)
        val beatScale = if (config.beatPulse && isActiveSignal) 1f + audioFrame.beatEnergy * 0.085f else 1f
        val rot = forceRotationPhase ?: trailBuffer.angleRad

        drawStageBackground(
            style = config.backgroundStyle,
            palette = palette,
            beatEnergy = if (isActiveSignal) audioFrame.beatEnergy else 0f,
            cx = cx,
            cy = cy,
            minDim = minDim,
        )

        val maxTrails = if (isActiveSignal && trailBuffer.history.size > 1) {
            (config.trailLength * 9f).toInt().coerceIn(0, trailBuffer.history.size - 1)
        } else {
            0
        }
        val baseThickness = config.lineThickness.dp.toPx()

        // Draw neon trail ghosts from oldest to newest
        for (i in 0 until maxTrails) {
            val histIndex = (trailBuffer.history.size - 1) - (maxTrails - i)
            if (histIndex !in trailBuffer.history.indices) continue
            val samples = trailBuffer.history[histIndex]
            val ageFrac = (i + 1).toFloat() / (maxTrails + 1).toFloat()
            val alpha = ageFrac * ageFrac * 0.42f * (0.4f + config.glowIntensity * 0.6f)
            val rotOffset = rot - (maxTrails - i) * config.rotationSpeed * 0.06f

            drawWaveGeometry(
                shape = config.shape,
                samples = samples,
                palette = palette,
                cx = cx,
                cy = cy,
                w = w,
                h = h,
                minDim = minDim * beatScale * (0.94f + ageFrac * 0.06f),
                rot = rotOffset,
                strokeWidth = baseThickness * (0.6f + ageFrac * 0.5f),
                alpha = alpha,
                mirror = config.mirrorWave,
                glow = false,
                glowStrength = 0f,
                phaseShift = trailBuffer.colorPhase,
            )
        }

        // Draw active wave with glow halo + crisp core (stays completely static when silent)
        drawWaveGeometry(
            shape = config.shape,
            samples = audioFrame.samples,
            palette = palette,
            cx = cx,
            cy = cy,
            w = w,
            h = h,
            minDim = minDim * beatScale,
            rot = rot,
            strokeWidth = baseThickness,
            alpha = 1f,
            mirror = config.mirrorWave,
            glow = config.glowIntensity > 0.08f,
            glowStrength = config.glowIntensity,
            phaseShift = trailBuffer.colorPhase,
        )

        if (ambientDimAlpha > 0f) {
            drawRect(color = Color.Black.copy(alpha = ambientDimAlpha.coerceIn(0f, 0.85f)))
        }
    }
}

private fun DrawScope.drawStageBackground(
    style: BackgroundStyle,
    palette: VisualizerPalette,
    beatEnergy: Float,
    cx: Float,
    cy: Float,
    minDim: Float,
) {
    drawRect(color = palette.backgroundBase)

    when (style) {
        BackgroundStyle.OBSIDIAN -> {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.backgroundGlow.copy(alpha = 0.25f + beatEnergy * 0.14f),
                        palette.backgroundBase,
                    ),
                    center = Offset(cx, cy),
                    radius = minDim * 0.9f,
                )
            )
        }

        BackgroundStyle.NEBULA -> {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.primaryAccent.copy(alpha = 0.16f + beatEnergy * 0.12f),
                        palette.backgroundGlow.copy(alpha = 0.42f),
                        palette.backgroundBase,
                    ),
                    center = Offset(cx * 0.72f, cy * 0.78f),
                    radius = minDim * 0.95f,
                )
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        palette.secondaryAccent.copy(alpha = 0.15f + beatEnergy * 0.1f),
                        Color.Transparent,
                    ),
                    center = Offset(cx * 1.32f, cy * 1.25f),
                    radius = minDim * 0.8f,
                )
            )
        }

        BackgroundStyle.EVA_GRID -> {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        palette.backgroundBase,
                        palette.backgroundGlow.copy(alpha = 0.52f),
                        palette.backgroundBase,
                    )
                )
            )
            val step = (minDim / 10f).coerceAtLeast(36f)
            val lineColor = palette.primaryAccent.copy(alpha = 0.08f + beatEnergy * 0.06f)
            var x = cx % step
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = cy % step
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }

        BackgroundStyle.RADAR_RINGS -> {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(palette.backgroundGlow.copy(alpha = 0.5f), palette.backgroundBase),
                    center = Offset(cx, cy),
                    radius = minDim * 0.85f,
                )
            )
            val ringColor = palette.primaryAccent.copy(alpha = 0.12f + beatEnergy * 0.07f)
            for (i in 1..5) {
                drawCircle(
                    color = ringColor,
                    radius = minDim * 0.11f * i,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2f),
                )
            }
            drawLine(ringColor, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 1f)
            drawLine(ringColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = 1f)
        }
    }
}

private fun DrawScope.drawWaveGeometry(
    shape: WaveShape,
    samples: FloatArray,
    palette: VisualizerPalette,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    minDim: Float,
    rot: Float,
    strokeWidth: Float,
    alpha: Float,
    mirror: Boolean,
    glow: Boolean,
    glowStrength: Float,
    phaseShift: Float,
) {
    val n = samples.size
    if (n < 4) return

    val rainbowColors = palette.colors.let { colors ->
        val shift = ((phaseShift % 1f) + 1f) % 1f
        val offsetIdx = (shift * colors.size).toInt()
        List(colors.size + 1) { i ->
            colors[(i + offsetIdx) % colors.size].copy(alpha = alpha)
        }
    }

    val brush = if (shape == WaveShape.LINE || shape == WaveShape.HELIX) {
        Brush.linearGradient(
            colors = rainbowColors,
            start = Offset(0f, cy),
            end = Offset(w, cy),
        )
    } else {
        Brush.sweepGradient(
            colors = rainbowColors,
            center = Offset(cx, cy),
        )
    }

    val passes = if (mirror) listOf(1f, -1f) else listOf(1f)
    for (dir in passes) {
        val path = buildShapePath(
            shape = shape,
            samples = samples,
            cx = cx,
            cy = cy,
            w = w,
            h = h,
            minDim = minDim,
            rot = rot,
            direction = dir,
        )

        if (glow) {
            drawPath(
                path = path,
                brush = brush,
                alpha = 0.22f * glowStrength,
                style = Stroke(
                    width = strokeWidth * (4.2f + glowStrength * 2.4f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
            drawPath(
                path = path,
                brush = brush,
                alpha = 0.48f * glowStrength,
                style = Stroke(
                    width = strokeWidth * 2.2f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        drawPath(
            path = path,
            brush = brush,
            alpha = alpha,
            style = Stroke(
                width = strokeWidth,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        // Bright crisp inner white filament on primary wave
        if (glow && dir > 0f) {
            drawPath(
                path = path,
                color = Color.White.copy(alpha = 0.55f * alpha),
                style = Stroke(
                    width = (strokeWidth * 0.34f).coerceAtLeast(1.2f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }
    }
}

private fun buildShapePath(
    shape: WaveShape,
    samples: FloatArray,
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    minDim: Float,
    rot: Float,
    direction: Float,
): Path {
    val path = Path()
    val n = samples.size
    val ampPx = minDim * 0.22f * direction

    when (shape) {
        WaveShape.LINE -> {
            val padX = w * 0.03f
            val spanX = w - padX * 2f
            for (i in 0 until n) {
                val t = i.toFloat() / (n - 1)
                val x = padX + spanX * t
                val y = cy + samples[i] * ampPx
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }

        WaveShape.HELIX -> {
            val padX = w * 0.04f
            val spanX = w - padX * 2f
            for (i in 0 until n) {
                val t = i.toFloat() / (n - 1)
                val x = padX + spanX * t
                val carrier = sin(t * 2f * PI.toFloat() * 3f + rot * 2f) * (minDim * 0.14f) * direction
                val y = cy + carrier + samples[i] * (minDim * 0.14f) * direction
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }

        WaveShape.CIRCLE -> {
            val baseR = minDim * 0.29f
            for (i in 0..n) {
                val idx = i % n
                val angle = (i.toFloat() / n) * 2f * PI.toFloat() + rot
                val r = baseR + samples[idx] * minDim * 0.14f * direction
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        WaveShape.SQUARE, WaveShape.RECTANGLE -> {
            val rx = if (shape == WaveShape.RECTANGLE) minDim * 0.40f else minDim * 0.30f
            val ry = if (shape == WaveShape.RECTANGLE) minDim * 0.23f else minDim * 0.30f
            for (i in 0..n) {
                val idx = i % n
                val u = i.toFloat() / n
                val p = perimeterSquarePoint(u, rx, ry)
                val disp = samples[idx] * minDim * 0.10f * direction
                val len = kotlin.math.sqrt(p.x * p.x + p.y * p.y).coerceAtLeast(1f)
                val px = p.x + (p.x / len) * disp
                val py = p.y + (p.y / len) * disp
                val rotated = rotateOffset(px, py, rot * 0.4f)
                val x = cx + rotated.x
                val y = cy + rotated.y
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        WaveShape.HEXAGON -> {
            val baseR = minDim * 0.31f
            for (i in 0..n) {
                val idx = i % n
                val angle = (i.toFloat() / n) * 2f * PI.toFloat() + rot
                val sides = 6f
                val sector = ((angle % (2f * PI.toFloat() / sides)) + 2f * PI.toFloat() / sides) % (2f * PI.toFloat() / sides)
                val poly = cos(PI.toFloat() / sides) / cos(sector - PI.toFloat() / sides)
                val r = baseR * poly + samples[idx] * minDim * 0.10f * direction
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        WaveShape.STAR -> {
            val baseR = minDim * 0.27f
            for (i in 0..n) {
                val idx = i % n
                val t = i.toFloat() / n
                val angle = t * 2f * PI.toFloat() + rot
                val starMod = 0.68f + 0.36f * abs(cos(5f * (t * PI.toFloat())))
                val r = baseR * starMod + samples[idx] * minDim * 0.12f * direction
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        WaveShape.SPIRAL -> {
            for (i in 0 until n) {
                val t = i.toFloat() / (n - 1)
                val angle = t * 2f * PI.toFloat() * 3.5f + rot
                val r = minDim * (0.04f + t * 0.34f) + samples[i] * minDim * 0.09f * direction
                val x = cx + cos(angle) * r
                val y = cy + sin(angle) * r
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
        }

        WaveShape.HEART -> {
            val scale = minDim * 0.019f
            for (i in 0..n) {
                val idx = i % n
                val t = (i.toFloat() / n) * 2f * PI.toFloat()
                val hx = 16f * sin(t).pow(3)
                val hy = -(13f * cos(t) - 5f * cos(2f * t) - 2f * cos(3f * t) - cos(4f * t))
                val ampBoost = 1f + samples[idx] * 0.32f * direction
                val p = rotateOffset(hx * scale * ampBoost, hy * scale * ampBoost, rot * 0.18f)
                val x = cx + p.x
                val y = cy + p.y
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        WaveShape.INFINITY -> {
            val scale = minDim * 0.36f
            for (i in 0..n) {
                val idx = i % n
                val t = (i.toFloat() / n) * 2f * PI.toFloat()
                val denom = 1f + sin(t) * sin(t)
                val lx = (scale * cos(t)) / denom
                val ly = (scale * sin(t) * cos(t)) / denom
                val boost = samples[idx] * minDim * 0.10f * direction
                val p = rotateOffset(lx, ly + boost, rot * 0.28f)
                val x = cx + p.x
                val y = cy + p.y
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
    }
    return path
}

private fun perimeterSquarePoint(u: Float, rx: Float, ry: Float): Offset {
    val seg = (u * 4f)
    return when {
        seg < 1f -> Offset(-rx + 2f * rx * seg, -ry)
        seg < 2f -> Offset(rx, -ry + 2f * ry * (seg - 1f))
        seg < 3f -> Offset(rx - 2f * rx * (seg - 2f), ry)
        else -> Offset(-rx, ry - 2f * ry * (seg - 3f))
    }
}

private fun rotateOffset(x: Float, y: Float, angleRad: Float): Offset {
    val c = cos(angleRad)
    val s = sin(angleRad)
    return Offset(x * c - y * s, x * s + y * c)
}
