package ru.ngknn.nibby.presentation.ui.theme

import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Проверяет выбор режима, фирменную палитру и контраст цветовых ролей */
class ThemeSelectionTest {
    /** Перебирает системный и явные режимы при обеих системных настройках */
    @Test
    fun explicitModeOverridesSystem() {
        val cases =
            listOf(
                Triple(NibbyThemeMode.System, false, false),
                Triple(NibbyThemeMode.System, true, true),
                Triple(NibbyThemeMode.Light, true, false),
                Triple(NibbyThemeMode.Dark, false, true),
            )
        cases.forEach { (mode, systemDark, expectedDark) ->
            assertEquals(ThemeSelection(expectedDark, false), selectTheme(systemDark, 36, mode))
        }
    }

    /** Проверяет опцию на нижней версии платформы и на границе поддержки Material You */
    @Test
    fun dynamicColorsRequireOptInAndAndroid12() {
        for (sdk in listOf(26, 30, 31, 36)) {
            for (dark in listOf(false, true)) {
                assertFalse(selectTheme(dark, sdk, dynamicColor = false).dynamic)
                assertEquals(ThemeSelection(dark, sdk >= 31), selectTheme(dark, sdk, dynamicColor = true))
            }
        }
    }

    /** Проверяет фон и основной цвет в схемах по умолчанию */
    @Test
    fun defaultUsesBrandedColors() {
        assertEquals(ThemeSelection(false, false), selectTheme(systemDark = false, sdk = 36))
        assertEquals(ThemeSelection(true, false), selectTheme(systemDark = true, sdk = 36))
        assertEquals(Color(0xFF2E5B6E), LightNibbyColors.primary)
        assertEquals(Color(0xFFF2F8F9), LightNibbyColors.background)
        assertEquals(Color(0xFF5FA8B8), DarkNibbyColors.primary)
        assertEquals(Color(0xFF0F1E26), DarkNibbyColors.background)
    }

    /** Проверяет пары цветов в контролах и статусах */
    @Test
    fun brandedTextHasEnoughContrast() {
        for ((colors, errorText) in listOf(LightNibbyColors to LightErrorText, DarkNibbyColors to DarkNibbyColors.error)) {
            val textPairs =
                listOf(
                    colors.onSurface to colors.surface,
                    colors.onSurfaceVariant to colors.surface,
                    colors.onSurfaceVariant to colors.background,
                    colors.onPrimary to colors.primary,
                    colors.primary to colors.surface,
                    colors.onPrimaryContainer to colors.primaryContainer,
                    colors.onErrorContainer to colors.errorContainer,
                    colors.onError to colors.error,
                    errorText to colors.surface,
                )
            for ((text, background) in textPairs) {
                assertTrue(contrastRatio(text, background) >= 4.5f)
            }
            assertTrue(contrastRatio(colors.error, colors.surface) >= 3f)
        }
    }

    /** Проверяет, что дополнительные роли используют цвета Nibby в обеих темах */
    @Test
    fun extraMaterialRolesUseBrandedColors() {
        val light = LightNibbyColors
        val dark = DarkNibbyColors
        for ((colors, inverse) in listOf(light to dark, dark to light)) {
            assertEquals(colors.primary, colors.secondary)
            assertEquals(colors.primary, colors.tertiary)
            assertEquals(colors.primaryContainer, colors.secondaryContainer)
            assertEquals(colors.primaryContainer, colors.tertiaryContainer)
            assertEquals(colors.surface, colors.surfaceContainerHigh)
            assertEquals(colors.surface, colors.surfaceContainerHighest)
            assertEquals(colors.onSurface, colors.contentColorFor(colors.surface))
            assertEquals(colors.onErrorContainer, colors.contentColorFor(colors.errorContainer))
            assertEquals(colors.background, colors.surfaceVariant)
            assertEquals(inverse.surface, colors.inverseSurface)
            assertEquals(inverse.primary, colors.inversePrimary)
            assertEquals(light.primaryContainer, colors.primaryFixed)
            assertEquals(light.primaryContainer, colors.secondaryFixed)
            assertEquals(light.primaryContainer, colors.tertiaryFixed)
        }
    }

    /** Проверяет замену цвета ошибки при низком контрасте системной палитры */
    @Test
    fun dynamicErrorTextKeepsContrast() {
        assertEquals(Color.Black, readableErrorColor(Color.LightGray, Color.White, Color.Black))
        assertEquals(Color.Red, readableErrorColor(Color.Red, Color.Black, Color.White))
    }
}
