package ru.ngknn.nibby

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import dagger.hilt.android.AndroidEntryPoint
import ru.ngknn.nibby.data.hardware.CameraBarcodeScanner
import ru.ngknn.nibby.presentation.LocalBarcodePreview
import ru.ngknn.nibby.presentation.NibbyRoot
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode
import javax.inject.Inject

/** Главная Activity приложения */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var cameraScanner: CameraBarcodeScanner

    /** Настраивает и запускает интерфейс */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = getPreferences(MODE_PRIVATE)
        val mode = mutableStateOf(NibbyThemeMode.entries.find { it.name == preferences.getString("theme", null) } ?: NibbyThemeMode.System)
        setContent {
            val systemDark = LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val dark =
                when (mode.value) {
                    NibbyThemeMode.System -> systemDark
                    NibbyThemeMode.Light -> false
                    NibbyThemeMode.Dark -> true
                }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            CompositionLocalProvider(
                LocalBarcodePreview provides { modifier ->
                    val owner = LocalLifecycleOwner.current
                    AndroidView(
                        factory = { cameraScanner.attach(it, owner) },
                        modifier = modifier,
                        onRelease = cameraScanner::detach,
                        update = {},
                    )
                },
            ) {
                NibbyRoot(mode.value) { selected ->
                    preferences.edit().putString("theme", selected.name).apply()
                    mode.value = selected
                }
            }
        }
    }
}
