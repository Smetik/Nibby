package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.theme.NibbyBorderWidth
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTextStyles

/** Переключатель вида запасов. Индекс 0 соответствует списку, индекс 1 соответствует полкам */
@Composable
fun NibbyViewSwitch(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(NibbyBorderWidth, colors.outline),
        color = colors.surface,
    ) {
        Row(
            modifier =
                Modifier
                    .selectableGroup()
                    .height(IntrinsicSize.Min)
                    .padding(horizontal = NibbySpacing.extraSmall),
            horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small),
        ) {
            ViewSegment(
                label = stringResource(R.string.nibby_view_list),
                icon = R.drawable.nibby_ic_menu,
                selected = selectedIndex == 0,
                onClick = { onSelect(0) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            ViewSegment(
                label = stringResource(R.string.nibby_view_shelves),
                icon = R.drawable.nibby_ic_shelves,
                selected = selectedIndex == 1,
                onClick = { onSelect(1) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ViewSegment(
    label: String,
    icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(11.dp)
    val contentColor = if (selected) colors.onPrimary else colors.primary
    FlowRow(
        modifier =
            modifier
                .heightIn(min = NibbySpacing.minTouchTarget)
                .clip(shape)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .padding(vertical = NibbySpacing.extraSmall)
                .background(if (selected) colors.primary else colors.surface, shape)
                .padding(
                    start = NibbySpacing.extraSmall,
                    end = NibbySpacing.extraLarge,
                    top = NibbySpacing.extraSmall,
                    bottom = NibbySpacing.extraSmall,
                ),
        horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall, Alignment.CenterVertically),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(21.dp),
            tint = contentColor,
        )
        Text(text = label, color = contentColor, style = NibbyTextStyles.viewLabel)
    }
}
