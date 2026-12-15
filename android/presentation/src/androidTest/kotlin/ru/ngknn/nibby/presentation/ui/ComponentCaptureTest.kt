package ru.ngknn.nibby.presentation.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.presentation.ui.preview.ButtonSamples
import ru.ngknn.nibby.presentation.ui.preview.ControlSamples
import ru.ngknn.nibby.presentation.ui.preview.FieldSamples
import ru.ngknn.nibby.presentation.ui.preview.PreviewPanel
import ru.ngknn.nibby.presentation.ui.preview.ProductSamples
import ru.ngknn.nibby.presentation.ui.preview.StatusSamples
import ru.ngknn.nibby.presentation.ui.preview.ThemeSamples
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode
import java.io.File

/** Сохраняет рендеры для визуальной проверки по явному параметру запуска */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ComponentCaptureTest {
    @get:Rule
    val compose = createComposeRule()

    /** Снимает одну группу компонентов с системным масштабом шрифта */
    @Test
    fun captureComponents() {
        val arguments = InstrumentationRegistry.getArguments()
        val group = arguments.getString("nibbyCaptureGroup")
        assumeTrue(group in listOf("forms", "products", "controls"))
        val width = if (group == "controls") 320 else 390
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val output = File(context.cacheDir, "nibby-component-captures")
        val fontScale = context.resources.configuration.fontScale
        assertTrue(output.isDirectory || output.mkdirs())
        val mode = if (arguments.getString("nibbyCaptureDark") == "true") NibbyThemeMode.Dark else NibbyThemeMode.Light
        compose.setContent {
            NibbyTheme(mode = mode) {
                Surface(
                    modifier = Modifier.width(width.dp).testTag("capture"),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    Column {
                        when (group) {
                            "forms" -> {
                                PreviewPanel {
                                    ThemeSamples()
                                    ButtonSamples()
                                    FieldSamples()
                                }
                            }

                            "products" -> {
                                PreviewPanel {
                                    ProductSamples()
                                    StatusSamples()
                                }
                            }

                            "controls" -> {
                                ControlSamples()
                            }
                        }
                    }
                }
            }
        }
        val image = compose.onNodeWithTag("capture").captureToImage().asAndroidBitmap()
        val file = File(output, "$group-${mode.name.lowercase()}-$width-$fontScale.png")
        file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
