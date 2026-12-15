package ru.ngknn.nibby.presentation.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Цвета, для которых в Figma есть отдельные роли */
private class Palette(
    val primary: Color,
    val onPrimary: Color,
    val background: Color,
    val surface: Color,
    val onSurface: Color,
    val secondaryText: Color,
    val outline: Color,
    val primaryContainer: Color,
    val error: Color,
)

private val LightPalette =
    Palette(
        primary = Color(0xFF2E5B6E),
        onPrimary = Color.White,
        background = Color(0xFFF2F8F9),
        surface = Color.White,
        onSurface = Color(0xFF18313D),
        secondaryText = Color(0xFF5E737D),
        outline = Color(0xFF91A7B0),
        primaryContainer = Color(0xFFCFE5E8),
        error = Color(0xFFC65A4E),
    )

private val DarkPalette =
    Palette(
        primary = Color(0xFF5FA8B8),
        onPrimary = Color(0xFF0E1E26),
        background = Color(0xFF0F1E26),
        surface = Color(0xFF14262F),
        onSurface = Color(0xFFEAF4F6),
        secondaryText = Color(0xFFA9BEC5),
        outline = Color(0xFF4F6872),
        primaryContainer = Color(0xFF21414D),
        error = Color(0xFFE07A70),
    )

private val Scrim = Color(0xFF152A35)

internal val LightNibbyColors = LightPalette.toColorScheme(inverse = DarkPalette, onError = Color.Black)
internal val DarkNibbyColors = DarkPalette.toColorScheme(inverse = LightPalette, onError = DarkPalette.onPrimary)
internal val LightErrorText = Color(0xFFA64036)

// Дополнительные роли используют существующие пары, а fixed-цвета одинаковы в обеих темах
private fun Palette.toColorScheme(
    inverse: Palette,
    onError: Color,
): ColorScheme =
    ColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onSurface,
        inversePrimary = inverse.primary,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onSurface,
        tertiary = primary,
        onTertiary = onPrimary,
        tertiaryContainer = primaryContainer,
        onTertiaryContainer = onSurface,
        background = background,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = background,
        onSurfaceVariant = secondaryText,
        surfaceTint = primary,
        inverseSurface = inverse.surface,
        inverseOnSurface = inverse.onSurface,
        error = error,
        onError = onError,
        errorContainer = error,
        onErrorContainer = onError,
        outline = outline,
        outlineVariant = outline,
        scrim = Scrim,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        surfaceContainerLow = surface,
        surfaceContainerLowest = surface,
        primaryFixed = LightPalette.primaryContainer,
        primaryFixedDim = LightPalette.primaryContainer,
        onPrimaryFixed = LightPalette.onSurface,
        onPrimaryFixedVariant = LightPalette.primary,
        secondaryFixed = LightPalette.primaryContainer,
        secondaryFixedDim = LightPalette.primaryContainer,
        onSecondaryFixed = LightPalette.onSurface,
        onSecondaryFixedVariant = LightPalette.primary,
        tertiaryFixed = LightPalette.primaryContainer,
        tertiaryFixedDim = LightPalette.primaryContainer,
        onTertiaryFixed = LightPalette.onSurface,
        onTertiaryFixedVariant = LightPalette.primary,
    )

internal fun contrastRatio(
    first: Color,
    second: Color,
): Float {
    val firstLuminance = first.luminance()
    val secondLuminance = second.luminance()
    return (maxOf(firstLuminance, secondLuminance) + 0.05f) /
        (minOf(firstLuminance, secondLuminance) + 0.05f)
}

internal fun readableErrorColor(
    error: Color,
    surface: Color,
    onSurface: Color,
): Color = if (contrastRatio(error, surface) >= 4.5f) error else onSurface
