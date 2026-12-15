package ru.ngknn.nibby.presentation.ui

import android.graphics.Paint
import android.os.Build
import android.util.Log
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode

/** Проверяет фирменные и системные цвета на устройстве */
@RunWith(AndroidJUnit4::class)
class ThemeRenderingTest {
    @get:Rule
    val compose = createComposeRule()

    /** Сверяет обе темы с Material You, а на ранних API с фирменными цветами */
    @Test
    fun rendersBrandByDefaultAndUsesSystemColorsOnRequest() {
        val actual = mutableMapOf<Pair<NibbyThemeMode, Boolean>, List<Color>>()
        val expected = mutableMapOf<Pair<NibbyThemeMode, Boolean>, List<Color>>()
        compose.setContent {
            val context = LocalContext.current
            for (mode in listOf(NibbyThemeMode.Light, NibbyThemeMode.Dark)) {
                val dark = mode == NibbyThemeMode.Dark
                val brand =
                    if (dark) {
                        listOf(Color(0xFF5FA8B8), Color(0xFF0F1E26), Color(0xFF21414D))
                    } else {
                        listOf(Color(0xFF2E5B6E), Color(0xFFF2F8F9), Color(0xFFCFE5E8))
                    }
                for (dynamic in listOf(false, true)) {
                    NibbyTheme(mode = mode, dynamicColor = dynamic) {
                        val colors = MaterialTheme.colorScheme
                        SideEffect {
                            val key = mode to dynamic
                            actual[key] = listOf(colors.primary, colors.background, colors.primaryContainer)
                            expected[key] =
                                if (dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    val system = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                                    listOf(system.primary, system.background, system.primaryContainer)
                                } else {
                                    brand
                                }
                        }
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(4, actual.size)
            assertEquals(expected, actual)
            actual.forEach { (key, colors) ->
                val hex = colors.joinToString { it.toArgb().toUInt().toString(16) }
                Log.i("NibbyThemeTest", "${key.first}, dynamic=${key.second}: $hex")
            }
        }
    }

    /** Проверяет кириллицу, знак валюты, номер и цифры в обоих локальных шрифтах */
    @Test
    fun bundledFontsHaveRequiredGlyphs() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val required = listOf(0x0401, 0x0451, 0x041C, 0x2116, 0x20BD) + (0x30..0x39)
        for (font in listOf(R.font.manrope_variable, R.font.roboto_variable)) {
            val paint = Paint().apply { typeface = resources.getFont(font) }
            for (point in required) {
                assertTrue("U+${point.toString(16)}", paint.hasGlyph(point.toChar().toString()))
            }
        }
    }
}
