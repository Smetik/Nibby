package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.theme.LocalNibbyErrorText
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

/** Строка продукта с готовой подписью остатка и признаками доступа и малого запаса */
@Composable
fun NibbyProductRow(
    title: String,
    remainingText: String,
    isPersonal: Boolean,
    isLowStock: Boolean,
    image: Painter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageColorFilter: ColorFilter? = null,
) {
    val colors = MaterialTheme.colorScheme
    val access =
        stringResource(if (isPersonal) R.string.nibby_product_personal else R.string.nibby_product_shared)
    val remainingLabel =
        if (isLowStock) stringResource(R.string.nibby_product_low_stock_label, remainingText) else remainingText

    Surface(
        onClick = onClick,
        modifier =
            modifier.heightIn(min = 80.dp).semantics {
                role = Role.Button
                stateDescription = access
            },
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(modifier = Modifier.padding(start = NibbySpacing.small, end = 15.dp)) {
            Image(
                painter = image,
                contentDescription = null,
                modifier = Modifier.padding(top = NibbySpacing.small).size(58.dp),
                colorFilter = imageColorFilter,
            )
            Column(
                modifier = Modifier.weight(1f).padding(start = 22.dp, top = 14.dp, bottom = NibbySpacing.medium),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = remainingLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isLowStock) LocalNibbyErrorText.current else colors.onSurface,
                )
            }
            if (isPersonal) {
                Icon(
                    painter = painterResource(R.drawable.nibby_ic_user),
                    contentDescription = null,
                    modifier = Modifier.padding(start = NibbySpacing.extraSmall, top = 17.dp).size(18.dp),
                    tint = colors.primary,
                )
            }
        }
    }
}
