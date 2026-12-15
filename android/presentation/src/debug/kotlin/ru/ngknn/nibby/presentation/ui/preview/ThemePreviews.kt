package ru.ngknn.nibby.presentation.ui.preview

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme

@Preview(name = "Светлая", widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Темная", widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
internal annotation class NibbyThemePreviews

@Preview(name = "Светлая 320 dp · 200%", widthDp = 320, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_NO)
@Preview(name = "Темная 320 dp · 200%", widthDp = 320, fontScale = 2f, uiMode = Configuration.UI_MODE_NIGHT_YES)
internal annotation class NibbyFontScalePreviews

@NibbyThemePreviews
@Composable
private fun ThemePreview() {
    NibbyTheme {
        PreviewPanel { ThemeSamples() }
    }
}

@Preview(name = "Material You · светлая", group = "Dynamic", apiLevel = 31, widthDp = 390)
@Preview(name = "Material You · темная", group = "Dynamic", apiLevel = 31, widthDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DynamicThemePreview() {
    NibbyTheme(dynamicColor = true) {
        PreviewPanel {
            ThemeSamples()
            ButtonSamples()
        }
    }
}

@Composable
internal fun PreviewPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(NibbySpacing.screen),
            verticalArrangement = Arrangement.spacedBy(NibbySpacing.small),
            content = content,
        )
    }
}

@Composable
internal fun ThemeSamples() {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Text("Nibby", style = typography.displaySmall)
    Text("Добавить покупку", style = typography.headlineSmall)
    Text("Остатки продуктов", style = typography.titleLarge)
    Text("Покупка № 12 · 149,90 ₽", style = typography.bodyLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall)) {
        listOf(
            colors.primary,
            colors.onPrimary,
            colors.background,
            colors.surface,
            colors.onSurface,
            colors.onSurfaceVariant,
            colors.outline,
            colors.primaryContainer,
            colors.error,
        ).forEach { color ->
            Box(Modifier.weight(1f).height(NibbySpacing.extraLarge).background(color, MaterialTheme.shapes.medium))
        }
    }
}
