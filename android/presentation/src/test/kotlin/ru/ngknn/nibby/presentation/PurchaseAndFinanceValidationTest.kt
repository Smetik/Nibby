package ru.ngknn.nibby.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.presentation.finance.buyoutActions
import ru.ngknn.nibby.presentation.finance.debtAmount
import ru.ngknn.nibby.presentation.stock.PurchaseDraft
import ru.ngknn.nibby.presentation.stock.validate

class PurchaseAndFinanceValidationTest {
    @Test
    fun rejectsInvalidPurchaseFieldsTogether() {
        val invalid = PurchaseDraft(quantity = "1.5", price = "10,123", date = "2026-02-31")
        val result = invalid.validate(emptySet(), null)
        assertNull(result.input)
        assertEquals(setOf("name", "unit", "quantity", "price", "date", "payer", "mode"), result.errors.keys)
    }

    @Test
    fun convertsPriceAndUsesConfirmedActiveParticipants() {
        val draft =
            PurchaseDraft(
                name = " Молоко ",
                unit = ProductUnit.ML,
                quantity = "1000",
                price = "150,50",
                payer = account.id,
                mode = SplitMode.EQUAL,
                participants = setOf(account.id),
            )
        val input = requireNotNull(draft.validate(setOf(account.id), account.id).input)
        assertEquals("Молоко", input.name)
        assertEquals(MoneyMinor(15050), input.totalCost)
        assertEquals(SplitSelection.Equal.create(listOf(account.id)), input.split)
        assertNull(draft.validate(emptySet(), account.id).input)
    }

    @Test
    fun debtAmountCannotExceedConfirmedBalance() {
        assertEquals(MoneyMinor(150), debtAmount("1,50", MoneyMinor(150)))
        assertNull(debtAmount("1,51", MoneyMinor(150)))
        assertNull(debtAmount("0", MoneyMinor(150)))
    }

    @Test
    fun paymentConfirmationIsAvailableToSellerAfterPaymentMark() {
        val expected = listOf(BuyoutAction.CONFIRM_PAYMENT, BuyoutAction.REJECT_PAYMENT)
        assertEquals(expected, buyoutActions(BuyoutState.PAYMENT_MARKED, seller = true, buyer = false))
        assertEquals(emptyList<BuyoutAction>(), buyoutActions(BuyoutState.PAYMENT_MARKED, seller = false, buyer = true))
    }
}
