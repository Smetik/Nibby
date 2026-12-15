package ru.ngknn.nibby.domain.validation

import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.FieldIssue
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.hasValidText
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.model.isBarcode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

/** Преобразует текст формы в проверенные доменные значения */
object InputValidation {
    private val wholeNumber = Regex("[0-9]+")
    private val rubles = Regex("([0-9]+)(?:[.,]([0-9]{1,2}))?")
    private val isoDate = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

    /** Читает штрихкод вручную и сохраняет ведущие нули */
    fun parseBarcode(raw: String): Outcome<Barcode> {
        val value = raw.trim()
        return if (isBarcode(value)) Outcome.Success(Barcode(value)) else invalid("barcode", "FORMAT")
    }

    /** Убирает внешние пробелы кода приглашения и сохраняет регистр */
    fun parseInvitationCode(raw: String): Outcome<InvitationCode> {
        val value = raw.trim()
        return if (hasValidText(value, 8..64)) {
            Outcome.Success(InvitationCode(value))
        } else {
            invalid("code", "FORMAT")
        }
    }

    /** Читает целое количество в базовой единице, включая нулевой остаток */
    fun parseQuantity(raw: String): Outcome<Quantity> {
        val value = raw.trim()
        if (!wholeNumber.matches(value)) return invalid("quantity", "FORMAT")
        val quantity = value.toLongOrNull() ?: return Outcome.Failure(DomainError.NumericOverflow())
        return Outcome.Success(Quantity(quantity))
    }

    /** Переводит рубли в копейки без округления или потери точности */
    fun parseRubles(raw: String): Outcome<MoneyMinor> {
        val match = rubles.matchEntire(raw.trim()) ?: return invalid("amount", "FORMAT")
        val (whole, fractional) = match.destructured
        val minor =
            (whole + fractional.padEnd(2, '0')).toLongOrNull()
                ?: return Outcome.Failure(DomainError.NumericOverflow())
        return Outcome.Success(MoneyMinor(minor))
    }

    /** Читает существующую дату покупки в формате ГГГГ-ММ-ДД */
    fun parsePurchaseDate(raw: String): Outcome<LocalDate> {
        val value = raw.trim()
        if (!isoDate.matches(value)) return invalid("purchaseDate", "FORMAT")
        val date =
            try {
                LocalDate.parse(value)
            } catch (_: DateTimeParseException) {
                return invalid("purchaseDate", "FORMAT")
            }
        return validated(listOfNotNull(dateIssue(date))) { Outcome.Success(date) }
    }
}

internal fun normalizeEmail(value: String): String = value.trim().lowercase(Locale.ROOT)

private val emailPattern = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")

internal fun emailIssue(email: String): FieldIssue? =
    issueUnless(
        email.length <= 254 && hasValidText(email, 3..254) && email.matches(emailPattern),
        "email",
        "FORMAT",
    )

internal fun textIssue(
    value: String,
    field: String,
    length: IntRange,
): FieldIssue? = issueUnless(hasValidText(value, length), field, "FORMAT")

internal fun dateIssue(date: LocalDate): FieldIssue? = issueUnless(date.year in 1..9999, "purchaseDate", "RANGE")

internal fun quantityIssue(
    quantity: Quantity,
    field: String = "quantity",
): FieldIssue? = issueUnless(quantity.value > 0, field, "RANGE")

internal fun splitIssue(split: SplitSelection): FieldIssue? {
    if (split !is SplitSelection.Equal) return null
    val participants = split.participantUserIds
    return when {
        participants.isEmpty() -> FieldIssue("participantUserIds", "REQUIRED")
        participants.size != participants.toSet().size -> FieldIssue("participantUserIds", "DUPLICATE")
        else -> null
    }
}

internal fun pageIssues(page: PageRequest): List<FieldIssue> =
    listOfNotNull(
        issueUnless(page.limit in 1..100, "limit", "RANGE"),
        issueUnless(page.offset >= 0, "offset", "RANGE"),
    )

internal fun historyIssues(filter: HistoryFilter): List<FieldIssue> =
    listOfNotNull(
        filter.kind?.let { textIssue(it.value, "kind", 0..40) },
        issueUnless(filter.from == null || filter.to == null || filter.from <= filter.to, "from", "INCONSISTENT"),
    )

internal fun issueUnless(
    valid: Boolean,
    field: String,
    reason: String,
): FieldIssue? = if (valid) null else FieldIssue(field, reason)

internal fun localValidation(issues: List<FieldIssue>): DomainError.Validation =
    DomainError.Validation.create(issues, ValidationOrigin.LOCAL)

private fun invalid(
    field: String,
    reason: String,
): Outcome.Failure = Outcome.Failure(localValidation(listOf(FieldIssue(field, reason))))

internal inline fun <T> validated(
    issues: List<FieldIssue>,
    action: () -> Outcome<T>,
): Outcome<T> = if (issues.isEmpty()) action() else Outcome.Failure(localValidation(issues))
