package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTextStyles

/** Подпись и декоративная иконка вкладки нижней панели */
data class NibbyBottomBarItem(
    val label: String,
    val icon: Painter,
)

/** Нижняя панель с выбранной вкладкой и обработчиком выбора по индексу */
@Composable
fun NibbyBottomBar(
    items: List<NibbyBottomBarItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, color = colors.surface, shape = RoundedCornerShape(18.dp)) {
        Row(
            modifier =
                Modifier
                    .selectableGroup()
                    .height(IntrinsicSize.Min)
                    .padding(start = 7.dp, end = 3.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall),
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val color = if (selected) colors.primary else colors.onSurfaceVariant
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 66.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = { onSelect(index) })
                            .padding(top = 6.dp, bottom = NibbySpacing.small),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Box(
                        Modifier
                            .width(46.dp)
                            .height(32.dp)
                            .background(
                                if (selected) colors.primary else androidx.compose.ui.graphics.Color.Transparent,
                                MaterialTheme.shapes.medium,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(item.icon, null, Modifier.size(NibbySpacing.extraLarge), tint = if (selected) colors.onPrimary else color)
                    }
                    Text(
                        text = item.label,
                        color = color,
                        style = if (selected) NibbyTextStyles.selectedTabLabel else NibbyTextStyles.tabLabel,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
