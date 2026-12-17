package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.theme.NibbyBorderWidth
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

/** Оформление основной или вторичной кнопки */
enum class NibbyButtonVariant {
    Primary,
    Secondary,
    Destructive,
}

/** Показывает действие и блокирует повторный вызов во время загрузки */
@Composable
fun NibbyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: NibbyButtonVariant = NibbyButtonVariant.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val actionable = enabled && !loading
    val primary = variant == NibbyButtonVariant.Primary
    val actionColor = if (variant == NibbyButtonVariant.Destructive) colors.error else colors.primary
    Button(
        onClick = onClick,
        modifier =
            modifier.sizeIn(
                minWidth = NibbySpacing.minTouchTarget,
                minHeight = NibbySpacing.minTouchTarget,
            ),
        enabled = actionable,
        shape = MaterialTheme.shapes.medium,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = if (primary) colors.primary else colors.surface,
                contentColor = if (primary) colors.onPrimary else actionColor,
                disabledContainerColor = if (primary) colors.primaryContainer else colors.surface,
                disabledContentColor = if (primary) colors.onPrimaryContainer else colors.onSurfaceVariant,
            ),
        elevation = null,
        border = if (primary) null else BorderStroke(NibbyBorderWidth, if (actionable) actionColor else colors.outline),
        contentPadding = PaddingValues(horizontal = NibbySpacing.large, vertical = NibbySpacing.small),
    ) {
        Text(
            text = if (loading) stringResource(R.string.nibby_loading) else text,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
    }
}
