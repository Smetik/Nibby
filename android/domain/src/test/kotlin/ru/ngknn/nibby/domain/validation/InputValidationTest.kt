package ru.ngknn.nibby.domain.validation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Quantity

/** Проверяет преобразование значений формы и граничный ввод */
class InputValidationTest {
    /** Деньги переводятся в копейки точно и без переполнения */
    @Test
    fun parsesRublesExactly() {
        assertEquals(Outcome.Success(MoneyMinor(0)), InputValidation.parseRubles("0"))
        assertEquals(Outcome.Success(MoneyMinor(1)), InputValidation.parseRubles("0.01"))
        assertEquals(Outcome.Success(MoneyMinor(150)), InputValidation.parseRubles(" 01,5 "))
        assertEquals(Outcome.Success(MoneyMinor(Long.MAX_VALUE)), InputValidation.parseRubles("92233720368547758.07"))
        assertEquals(Outcome.Failure(DomainError.NumericOverflow()), InputValidation.parseRubles("92233720368547758.08"))
        for (raw in listOf("-1", "+0", "1.005", "1e2", "1 000,00", "１.５", "")) {
            assertValidation(InputValidation.parseRubles(raw), "amount")
        }
    }

    /** Количество принимает целые базовые единицы и ведущие нули */
    @Test
    fun parsesWholeQuantityWithoutOverflow() {
        assertEquals(Outcome.Success(Quantity(0)), InputValidation.parseQuantity("0"))
        assertEquals(Outcome.Success(Quantity(1)), InputValidation.parseQuantity(" 00001 "))
        assertEquals(Outcome.Success(Quantity(Long.MAX_VALUE)), InputValidation.parseQuantity(Long.MAX_VALUE.toString()))
        assertEquals(Outcome.Failure(DomainError.NumericOverflow()), InputValidation.parseQuantity("9223372036854775808"))
        for (raw in listOf("-1", "1.5", "1,5", "1 5", "", "０")) {
            assertValidation(InputValidation.parseQuantity(raw), "quantity")
        }
    }

    /** Дата проверяет календарь, включая високосный день и диапазон года */
    @Test
    fun parsesCalendarDateStrictly() {
        val parsed = InputValidation.parsePurchaseDate(" 2024-02-29 ") as Outcome.Success
        assertEquals("2024-02-29", parsed.value.toString())
        for (raw in listOf("2025-02-29", "2024-00-01", "0000-01-01", "2024-1-01", "12.01.2026")) {
            assertValidation(InputValidation.parsePurchaseDate(raw), "purchaseDate")
        }
    }

    /** Код приглашения сохраняет регистр, штрихкод сохраняет ведущие нули */
    @Test
    fun keepsExactMeaningOfCodes() {
        assertEquals(Outcome.Success(Barcode("00123456")), InputValidation.parseBarcode(" 00123456 "))
        assertEquals(Outcome.Success(Barcode("00001234567890")), InputValidation.parseBarcode("00001234567890"))
        assertValidation(InputValidation.parseBarcode("000001234567890"), "barcode")
        assertValidation(InputValidation.parseBarcode("0012 3456"), "barcode")
        assertEquals(Outcome.Success(InvitationCode("AbCd-1234")), InputValidation.parseInvitationCode(" AbCd-1234 "))
        assertValidation(InputValidation.parseInvitationCode("A".repeat(65)), "code")
    }

    /** Длина текста измеряется в кодовых точках и исключает поврежденные суррогаты и NUL */
    @Test
    fun validatesUnicodeCodePoints() {
        val glyph = "\uD83C\uDF4F"
        assertNull(textIssue(glyph.repeat(80), "name", 1..80))
        assertEquals("name", textIssue(glyph.repeat(81), "name", 1..80)?.field)
        assertNotNull(textIssue("a\uD800", "name", 1..80))
        assertNotNull(textIssue("a\uDC00", "name", 1..80))
        assertNotNull(textIssue("ab\u0000", "name", 1..80))
        assertEquals(Outcome.Success(InvitationCode(glyph.repeat(8))), InputValidation.parseInvitationCode(glyph.repeat(8)))
    }
}
