package ru.ngknn.nibby.presentation.flow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

/** Группирует данные одного объекта на поверхности */
@Composable
internal fun SummaryCard(
    modifier: Modifier = Modifier.fillMaxWidth(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(NibbySpacing.medium), verticalArrangement = Arrangement.spacedBy(NibbySpacing.small), content = content)
    }
}

/** Показывает самостоятельную строку списка или действие */
@Composable
internal fun SummaryRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = MaterialTheme.shapes.large
    val content: @Composable () -> Unit = {
        ListItem(
            headlineContent = { Text(title, style = MaterialTheme.typography.titleSmall) },
            supportingContent = subtitle?.let { label -> { Text(label) } },
            leadingContent = leading,
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }
    if (onClick == null) {
        Surface(Modifier.fillMaxWidth(), shape = shape, content = content)
    } else {
        Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = shape, content = content)
    }
}

/** Отделяет подпись поля от его значения */
@Composable
internal fun DetailLine(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NibbySpacing.medium), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
    }
}
