package ru.ngknn.nibby.presentation.ui.theme

import android.os.Build

/** Выбранный режим и возможность применить системную палитру */
internal data class ThemeSelection(
    val dark: Boolean,
    val dynamic: Boolean,
)

internal fun selectTheme(
    systemDark: Boolean,
    sdk: Int,
    mode: NibbyThemeMode = NibbyThemeMode.System,
    dynamicColor: Boolean = false,
): ThemeSelection =
    ThemeSelection(
        dark =
            when (mode) {
                NibbyThemeMode.System -> systemDark
                NibbyThemeMode.Light -> false
                NibbyThemeMode.Dark -> true
            },
        dynamic = dynamicColor && sdk >= Build.VERSION_CODES.S,
    )
