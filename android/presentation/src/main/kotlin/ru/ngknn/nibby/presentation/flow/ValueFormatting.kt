package ru.ngknn.nibby.presentation.flow

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import ru.ngknn.nibby.domain.model.MoneyMinor
import java.math.BigDecimal
import java.math.BigInteger
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Отображает точную сумму в рублях в выбранной локали */
internal fun MoneyMinor.displayAmount(locale: Locale): String = formatRubles(BigDecimal.valueOf(value, 2), locale)

private fun formatRubles(
    amount: BigDecimal,
    locale: Locale,
): String {
    val symbols = DecimalFormatSymbols.getInstance(locale)
    if (locale.language == "ru") symbols.groupingSeparator = ' '
    return DecimalFormat("#,##0.00", symbols).format(amount) + " ₽"
}

@Composable
internal fun MoneyMinor.rubles(): String = displayAmount(LocalConfiguration.current.locales[0])

/** Форматирует сумму серверных остатков без ограничения суммы по нескольким участникам */
@Composable
internal fun BigInteger.rubles(): String = formatRubles(BigDecimal(this, 2), LocalConfiguration.current.locales[0])

/** Определяет календарный день события в часовом поясе пользователя */
internal fun Instant.userDate(zone: ZoneId): LocalDate = atZone(zone).toLocalDate()

@Composable
internal fun LocalDate.displayDate(): String =
    format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0]))

@Composable
internal fun Instant.displayTime(): String =
    DateTimeFormatter
        .ofLocalizedDateTime(FormatStyle.SHORT)
        .withLocale(LocalConfiguration.current.locales[0])
        .withZone(ZoneId.systemDefault())
        .format(this)
