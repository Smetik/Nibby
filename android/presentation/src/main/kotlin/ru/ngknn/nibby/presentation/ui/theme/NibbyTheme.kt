package ru.ngknn.nibby.presentation.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

/** Режим темы приложения */
enum class NibbyThemeMode {
    System,
    Light,
    Dark,
}

internal val LocalNibbyErrorText = staticCompositionLocalOf { LightErrorText }

/** Применяет палитру Nibby или системные цвета Material You на Android 12 и новее */
@Composable
fun NibbyTheme(
    mode: NibbyThemeMode = NibbyThemeMode.System,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val sdk = Build.VERSION.SDK_INT
    val selection = selectTheme(isSystemInDarkTheme(), sdk, mode, dynamicColor)
    val context = LocalContext.current
    val colors =
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && selection.dynamic -> {
                if (selection.dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }

            selection.dark -> {
                DarkNibbyColors
            }

            else -> {
                LightNibbyColors
            }
        }
    val errorText =
        when {
            selection.dynamic -> readableErrorColor(colors.error, colors.surface, colors.onSurface)
            selection.dark -> colors.error
            else -> LightErrorText
        }

    CompositionLocalProvider(LocalNibbyErrorText provides errorText) {
        MaterialTheme(
            colorScheme = colors,
            typography = NibbyTypography,
            shapes = NibbyShapes,
            content = content,
        )
    }
}
