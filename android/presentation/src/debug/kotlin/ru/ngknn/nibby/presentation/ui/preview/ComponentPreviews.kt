package ru.ngknn.nibby.presentation.ui.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.components.NibbyBottomBar
import ru.ngknn.nibby.presentation.ui.components.NibbyBottomBarItem
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.components.NibbyErrorCard
import ru.ngknn.nibby.presentation.ui.components.NibbyOfflineBanner
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRow
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRowPlaceholder
import ru.ngknn.nibby.presentation.ui.components.NibbyTextField
import ru.ngknn.nibby.presentation.ui.components.NibbyViewSwitch
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme

@NibbyThemePreviews
@Composable
private fun ButtonsPreview() {
    NibbyTheme {
        PreviewPanel { ButtonSamples() }
    }
}

@NibbyThemePreviews
@Composable
private fun FieldsPreview() {
    NibbyTheme {
        PreviewPanel { FieldSamples() }
    }
}

@NibbyThemePreviews
@Composable
private fun ProductsPreview() {
    NibbyTheme {
        PreviewPanel { ProductSamples() }
    }
}

@NibbyThemePreviews
@Composable
private fun StatusPreview() {
    NibbyTheme {
        PreviewPanel { StatusSamples() }
    }
}

@NibbyThemePreviews
@Composable
private fun ControlsPreview() {
    NibbyTheme {
        ControlSamples()
    }
}

@NibbyFontScalePreviews
@Composable
private fun AccessibilityPreview() {
    NibbyTheme {
        PreviewPanel {
            NibbyButton("Добавить покупку", {}, Modifier.fillMaxWidth())
            NarrowFieldSample()
            LongProductSample()
            StatusSamples()
        }
    }
}

@NibbyFontScalePreviews
@Composable
private fun ControlsFontScalePreview() {
    NibbyTheme {
        ControlSamples()
    }
}

@Composable
internal fun ButtonSamples() {
    for (enabled in listOf(true, false)) {
        for (variant in NibbyButtonVariant.entries) {
            NibbyButton(
                text = "Добавить покупку",
                onClick = {},
                modifier = Modifier.width(188.dp),
                variant = variant,
                enabled = enabled,
            )
        }
    }
    NibbyButton("Добавить покупку", {}, Modifier.width(188.dp), loading = true)
}

@Composable
internal fun FieldSamples() {
    var empty by remember { mutableStateOf("") }
    var filled by remember { mutableStateOf("200") }
    var invalid by remember { mutableStateOf("900") }
    var password by remember { mutableStateOf("Nibby2026") }
    val width = Modifier.width(348.dp)
    val quantityLabel = "Количество, мл"
    val quantityHint = "Введите количество до 750 мл"
    NibbyTextField(
        value = empty,
        onValueChange = { empty = it },
        label = quantityLabel,
        modifier = width,
        placeholder = "200",
        supportingText = quantityHint,
    )
    NibbyTextField(
        value = invalid,
        onValueChange = { invalid = it },
        label = quantityLabel,
        modifier = width,
        errorText = "Доступно только 750 мл",
    )
    NibbyTextField(filled, { filled = it }, quantityLabel, width, supportingText = quantityHint)
    NibbyTextField("200", {}, quantityLabel, width, supportingText = quantityHint, enabled = false)
    NibbyTextField(
        value = password,
        onValueChange = { password = it },
        label = "Пароль",
        modifier = width,
        visualTransformation = PasswordVisualTransformation(),
    )
}

@Composable
internal fun ProductSamples() {
    val image = painterResource(R.drawable.nibby_sample_milk)
    for (personal in listOf(false, true)) {
        for (lowStock in listOf(false, true)) {
            NibbyProductRow(
                title = "Молоко Parmalat",
                remainingText = if (lowStock) "120 мл осталось" else "750 мл осталось",
                isPersonal = personal,
                isLowStock = lowStock,
                image = image,
                onClick = {},
                modifier = Modifier.width(352.dp),
            )
        }
    }
}

@Composable
internal fun StatusSamples() {
    NibbyProductRowPlaceholder()
    Text(
        text = stringResource(R.string.nibby_loading),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onBackground,
    )
    NibbyOfflineBanner(
        title = "Нет подключения",
        message = "Показаны сохраненные данные",
        modifier = Modifier.fillMaxWidth(),
    )
    NibbyErrorCard(
        title = "Не удалось обновить продукты",
        message = "Сервер временно недоступен",
        retryLabel = "Повторить",
        onRetry = {},
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
internal fun ControlSamples() {
    var listSelected by remember { mutableIntStateOf(0) }
    var shelvesSelected by remember { mutableIntStateOf(1) }
    var firstTab by remember { mutableIntStateOf(0) }
    var lastTab by remember { mutableIntStateOf(3) }
    val items = sampleBottomBarItems()
    Column(
        modifier = Modifier.background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.small),
    ) {
        PreviewPanel {
            NibbyViewSwitch(listSelected, { listSelected = it }, Modifier.fillMaxWidth())
            NibbyViewSwitch(shelvesSelected, { shelvesSelected = it }, Modifier.fillMaxWidth())
        }
        NibbyBottomBar(items, firstTab, { firstTab = it }, Modifier.fillMaxWidth())
        NibbyBottomBar(items, lastTab, { lastTab = it }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun sampleBottomBarItems(): List<NibbyBottomBarItem> =
    listOf(
        NibbyBottomBarItem("Холодильник", painterResource(R.drawable.nibby_ic_fridge)),
        NibbyBottomBarItem("История", painterResource(R.drawable.nibby_ic_history)),
        NibbyBottomBarItem("Долги", painterResource(R.drawable.nibby_ic_wallet)),
        NibbyBottomBarItem("Группа", painterResource(R.drawable.nibby_ic_users)),
    )

@Composable
internal fun NarrowFieldSample() {
    NibbyTextField(
        value = "800",
        onValueChange = {},
        label = "Количество для списания",
        errorText = "Указанное количество больше доступного остатка продукта",
    )
}

@Composable
internal fun LongProductSample() {
    NibbyProductRow(
        title = "Молоко пастеризованное от местного производителя",
        remainingText = "120 мл осталось",
        isPersonal = true,
        isLowStock = true,
        image = painterResource(R.drawable.nibby_sample_milk),
        onClick = {},
    )
}
