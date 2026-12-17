package ru.ngknn.nibby.presentation.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.theme.NibbyBorderWidth
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTextStyles

/** Рисует заглушку строки. Общее сообщение загрузки размещает вызывающий код */
@Composable
fun NibbyProductRowPlaceholder(modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primaryContainer
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(62.dp).background(color, MaterialTheme.shapes.medium))
        Column(
            modifier = Modifier.padding(top = 9.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(Modifier.width(175.dp).height(14.dp).background(color, RoundedCornerShape(7.dp)))
            Box(Modifier.width(117.dp).height(11.dp).background(color, RoundedCornerShape(6.dp)))
        }
    }
}

/** Сообщение о работе без сети и возможной неактуальности сохраненных данных */
@Composable
fun NibbyOfflineBanner(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(13.dp),
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = NibbySpacing.medium, end = NibbySpacing.small, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.nibby_ic_wifi_off),
                contentDescription = null,
                modifier = Modifier.size(23.dp),
                tint = colors.primary,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(NibbySpacing.small),
            ) {
                Text(text = title, style = NibbyTextStyles.offlineTitle)
                Text(text = message, style = NibbyTextStyles.offlineMessage)
            }
            if (onRetry != null) {
                IconButton(onClick = onRetry) {
                    Icon(painterResource(R.drawable.nibby_ic_refresh), stringResource(R.string.retry), tint = colors.primary)
                }
            }
        }
    }
}

/** Карточка ошибки с пояснением и действием для повторной попытки */
@Composable
fun NibbyErrorCard(
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(NibbyBorderWidth, colors.outline),
        colors =
            CardDefaults.outlinedCardColors(
                containerColor = colors.surface,
                contentColor = colors.onSurface,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = NibbySpacing.screen,
                        top = NibbySpacing.screen,
                        end = NibbySpacing.screen,
                        bottom = 20.dp,
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(R.drawable.nibby_ic_alert),
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = colors.primary,
            )
            Text(
                text = title,
                modifier = Modifier.padding(top = 20.dp),
                textAlign = TextAlign.Center,
                style = NibbyTextStyles.errorTitle,
            )
            Text(
                text = message,
                modifier = Modifier.padding(top = 10.dp).width(248.dp),
                color = colors.onSurfaceVariant,
                style = NibbyTextStyles.statusMessage,
            )
            NibbyButton(
                text = retryLabel,
                onClick = onRetry,
                modifier = Modifier.padding(top = 7.dp).width(250.dp),
                variant = NibbyButtonVariant.Secondary,
            )
        }
    }
}
