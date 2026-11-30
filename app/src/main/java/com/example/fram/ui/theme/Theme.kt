package com.example.fram.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * FRAM design tokens. Dark-only: neutral near-black surfaces + one soft accent.
 * Change `Accent` to re-brand the whole app.
 */

object FramColors {
    val Background = Color(0xFF0B0B0D)
    val Surface = Color(0xFF121215)
    val SurfaceContainer = Color(0xFF1A1A1F)
    val SurfaceContainerHigh = Color(0xFF222228)
    val Outline = Color(0xFF2C2C33)
    val OnSurface = Color(0xFFEDEDF0)
    val OnSurfaceVariant = Color(0xFF9A9AA6)

    val Accent = Color(0xFFC9B8FF)
    val OnAccent = Color(0xFF1E1440)
    val AccentContainer = Color(0xFF2D2550)
    val OnAccentContainer = Color(0xFFE6DEFF)
    val Error = Color(0xFFFFB4AB)
}

private val DarkScheme = darkColorScheme(
    primary = FramColors.Accent,
    onPrimary = FramColors.OnAccent,
    primaryContainer = FramColors.AccentContainer,
    onPrimaryContainer = FramColors.OnAccentContainer,
    secondary = FramColors.Accent,
    onSecondary = FramColors.OnAccent,
    secondaryContainer = FramColors.AccentContainer,
    onSecondaryContainer = FramColors.OnAccentContainer,
    background = FramColors.Background,
    onBackground = FramColors.OnSurface,
    surface = FramColors.Background,
    onSurface = FramColors.OnSurface,
    surfaceVariant = FramColors.SurfaceContainer,
    onSurfaceVariant = FramColors.OnSurfaceVariant,
    surfaceContainerLowest = FramColors.Background,
    surfaceContainerLow = FramColors.Surface,
    surfaceContainer = FramColors.Surface,
    surfaceContainerHigh = FramColors.SurfaceContainer,
    surfaceContainerHighest = FramColors.SurfaceContainerHigh,
    outline = FramColors.Outline,
    outlineVariant = FramColors.Outline,
    error = FramColors.Error,
)

private val FramTypography = Typography().run {
    copy(
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.Medium),
    )
}

private val FramShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

/** Spacing scale used across screens. */
object Space {
    val xs = 4.dp
    val s = 8.dp
    val m = 16.dp
    val l = 24.dp
    val xl = 32.dp
    /** Gap between grid cells. */
    val gridGap = 3.dp
    val listThumb = 64.dp
}

/** Small uppercase section header style (settings screen). */
val SectionHeaderStyle = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 1.sp,
    color = FramColors.OnSurfaceVariant,
)

@Composable
fun FramTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = FramTypography,
        shapes = FramShapes,
        content = content,
    )
}
