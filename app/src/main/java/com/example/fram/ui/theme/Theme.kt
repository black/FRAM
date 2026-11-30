package com.example.fram.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import com.example.fram.data.model.ThemeMode

/*
 * FRAM design tokens.
 *
 * Neutral surfaces + ONE accent colour chosen by the user (Settings). The
 * accent is turned into light/dark-appropriate tones automatically, so any
 * colour from the picker stays readable in both themes.
 */

/** Default accent (soft lavender). */
val DefaultAccent = Color(0xFFC9B8FF)

/** All colours of one theme (dark or light) for one accent. */
@Immutable
data class FramPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val outline: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val error: Color,
) {
    companion object {
        fun of(dark: Boolean, accent: Color): FramPalette {
            // Keep the picked hue and saturation; choose lightness per theme.
            val hsl = FloatArray(3).also { ColorUtils.colorToHSL(accent.toArgb(), it) }
            fun tone(lightness: Float, satScale: Float = 1f) =
                Color(ColorUtils.HSLToColor(floatArrayOf(hsl[0], (hsl[1] * satScale).coerceIn(0f, 1f), lightness)))
            return if (dark) FramPalette(
                isDark = true,
                background = Color(0xFF0B0B0D),
                surface = Color(0xFF121215),
                surfaceContainer = Color(0xFF1A1A1F),
                surfaceContainerHigh = Color(0xFF222228),
                outline = Color(0xFF2C2C33),
                onSurface = Color(0xFFEDEDF0),
                onSurfaceVariant = Color(0xFF9A9AA6),
                accent = tone(0.80f),
                onAccent = tone(0.14f),
                accentContainer = tone(0.24f, 0.55f),
                onAccentContainer = tone(0.90f),
                error = Color(0xFFFFB4AB),
            ) else FramPalette(
                isDark = false,
                background = Color(0xFFFAFAFC),
                surface = Color(0xFFF1F1F5),
                surfaceContainer = Color(0xFFE9E9EF),
                surfaceContainerHigh = Color(0xFFDFDFE7),
                outline = Color(0xFFCFCFD8),
                onSurface = Color(0xFF16161A),
                onSurfaceVariant = Color(0xFF5E5E6A),
                accent = tone(0.40f),
                onAccent = Color.White,
                accentContainer = tone(0.88f, 0.8f),
                onAccentContainer = tone(0.16f),
                error = Color(0xFFB3261E),
            )
        }
    }
}

val LocalFramPalette = staticCompositionLocalOf { FramPalette.of(dark = true, accent = DefaultAccent) }

/**
 * Theme-aware colours, read from the current [FramPalette]. Same names as
 * before, so screens don't care whether the theme is dark or light.
 */
object FramColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.surface
    val SurfaceContainer: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.surfaceContainer
    val SurfaceContainerHigh: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.surfaceContainerHigh
    val Outline: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.outline
    val OnSurface: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.onSurface
    val OnSurfaceVariant: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.onSurfaceVariant
    val Accent: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.accent
    val OnAccent: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.onAccent
    val AccentContainer: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.accentContainer
    val OnAccentContainer: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.onAccentContainer
    val Error: Color @Composable @ReadOnlyComposable get() = LocalFramPalette.current.error
}

private fun FramPalette.toColorScheme() = if (isDark) darkColorScheme(
    primary = accent, onPrimary = onAccent,
    primaryContainer = accentContainer, onPrimaryContainer = onAccentContainer,
    secondary = accent, onSecondary = onAccent,
    secondaryContainer = accentContainer, onSecondaryContainer = onAccentContainer,
    background = background, onBackground = onSurface,
    surface = background, onSurface = onSurface,
    surfaceVariant = surfaceContainer, onSurfaceVariant = onSurfaceVariant,
    surfaceContainerLowest = background, surfaceContainerLow = surface, surfaceContainer = surface,
    surfaceContainerHigh = surfaceContainer, surfaceContainerHighest = surfaceContainerHigh,
    outline = outline, outlineVariant = outline, error = error,
) else lightColorScheme(
    primary = accent, onPrimary = onAccent,
    primaryContainer = accentContainer, onPrimaryContainer = onAccentContainer,
    secondary = accent, onSecondary = onAccent,
    secondaryContainer = accentContainer, onSecondaryContainer = onAccentContainer,
    background = background, onBackground = onSurface,
    surface = background, onSurface = onSurface,
    surfaceVariant = surfaceContainer, onSurfaceVariant = onSurfaceVariant,
    surfaceContainerLowest = background, surfaceContainerLow = surface, surfaceContainer = surface,
    surfaceContainerHigh = surfaceContainer, surfaceContainerHighest = surfaceContainerHigh,
    outline = outline, outlineVariant = outline, error = error,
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

/** Small uppercase section header style (colour applied where used). */
val SectionHeaderStyle = TextStyle(
    fontSize = 12.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 1.sp,
)

/** Whether [mode] resolves to dark right now. */
@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

/**
 * App theme: dark or light (or follow the phone), with the user's accent.
 * Changing either in Settings re-themes the whole app instantly.
 */
@Composable
fun FramTheme(
    mode: ThemeMode = ThemeMode.DARK,
    accent: Color = DefaultAccent,
    content: @Composable () -> Unit,
) {
    val dark = mode.isDark()
    val palette = remember(dark, accent) { FramPalette.of(dark, accent) }
    CompositionLocalProvider(LocalFramPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = FramTypography,
            shapes = FramShapes,
            content = content,
        )
    }
}
