package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun OndaPrismaTheme(
    primaryAccent: Color = PrismaCyan,
    secondaryAccent: Color = PrismaMagenta,
    tertiaryAccent: Color = PrismaLime,
    content: @Composable () -> Unit,
) {
    val colorScheme = darkColorScheme(
        primary = primaryAccent,
        onPrimary = StudioVoid,
        primaryContainer = primaryAccent.copy(alpha = 0.18f),
        onPrimaryContainer = primaryAccent,
        secondary = secondaryAccent,
        onSecondary = StudioVoid,
        secondaryContainer = secondaryAccent.copy(alpha = 0.18f),
        onSecondaryContainer = secondaryAccent,
        tertiary = tertiaryAccent,
        onTertiary = StudioVoid,
        background = StudioVoid,
        onBackground = StudioTextPrimary,
        surface = StudioSurface,
        onSurface = StudioTextPrimary,
        surfaceVariant = StudioSurfaceElevated,
        onSurfaceVariant = StudioTextSecondary,
        surfaceContainerLowest = StudioVoid,
        surfaceContainerLow = StudioSurface,
        surfaceContainer = StudioSurfaceElevated,
        surfaceContainerHigh = StudioSurfaceHigh,
        outline = StudioBorder,
        outlineVariant = StudioBorder.copy(alpha = 0.55f),
        error = PrismaRed,
        onError = Color.White,
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        content = content,
    )
}
