package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow

private val DefaultMovingRainbowColors = listOf(
    Color(0xFFFF1E56),
    Color(0xFFFF8F00),
    Color(0xFFFFEE00),
    Color(0xFF00E676),
    Color(0xFF00E5FF),
    Color(0xFF536DFE),
    Color(0xFFD500F9),
)

@Composable
fun AnimatedRainbowText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    colors: List<Color> = DefaultMovingRainbowColors,
    cycleDurationMs: Int = 3400,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign = TextAlign.Start,
) {
    val seamlessColors = remember(colors) {
        val base = if (colors.size >= 2) colors else DefaultMovingRainbowColors
        base + base + listOf(base.first())
    }

    val transition = rememberInfiniteTransition(label = "rainbow_text_transition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleDurationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rainbow_text_progress",
    )

    // Slide a doubled gradient using universally supported TileMode.Clamp
    // to avoid TileMode.Repeated clipping issues on older Android/Skia backends.
    val span = 460f
    val startX = -span * (1f - progress)
    val animatedBrush = Brush.linearGradient(
        colors = seamlessColors,
        start = Offset(startX, 0f),
        end = Offset(startX + span * 2f, 24f),
        tileMode = TileMode.Clamp,
    )

    Text(
        text = text,
        style = style.copy(brush = animatedBrush),
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        textAlign = textAlign,
    )
}
