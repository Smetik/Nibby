package ru.ngknn.nibby.presentation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import ru.ngknn.nibby.presentation.navigation.NibbyNavHost
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode

internal data class ThemePreference(
    val mode: NibbyThemeMode,
    val update: (NibbyThemeMode) -> Unit,
)

internal val LocalThemePreference = staticCompositionLocalOf { ThemePreference(NibbyThemeMode.System) {} }

/** Устанавливает тему приложения и подключает корневую навигацию */
@Composable
fun NibbyRoot(
    mode: NibbyThemeMode = NibbyThemeMode.System,
    updateTheme: (NibbyThemeMode) -> Unit = {},
) {
    CompositionLocalProvider(LocalThemePreference provides ThemePreference(mode, updateTheme)) {
        NibbyTheme(mode = mode) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onBackground,
            ) {
                NibbyNavHost()
            }
        }
    }
}
