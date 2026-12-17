package ru.ngknn.nibby.presentation.finance

import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.validation.InputValidation

internal fun debtAmount(
    raw: String,
    max: MoneyMinor,
): MoneyMinor? = (InputValidation.parseRubles(raw) as? Outcome.Success)?.value?.takeIf { it.value in 1..max.value }

internal fun buyoutActions(
    state: BuyoutState,
    seller: Boolean,
    buyer: Boolean,
): List<BuyoutAction> =
    when {
        seller && state == BuyoutState.PROPOSED -> listOf(BuyoutAction.ACCEPT, BuyoutAction.REJECT)
        buyer && state in setOf(BuyoutState.ACCEPTED, BuyoutState.PAYMENT_REJECTED) -> listOf(BuyoutAction.MARK_PAID)
        seller && state == BuyoutState.PAYMENT_MARKED -> listOf(BuyoutAction.CONFIRM_PAYMENT, BuyoutAction.REJECT_PAYMENT)
        else -> emptyList()
    }
