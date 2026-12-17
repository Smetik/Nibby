package ru.ngknn.nibby.presentation.finance

import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.presentation.R

/** Возвращает ресурс подписи для типа долговой операции */
internal fun DebtOperationKind.labelRes() = if (this == DebtOperationKind.REPAYMENT) R.string.debt_repayment else R.string.debt_forgiveness

internal fun DebtOperationState.labelRes(): Int =
    when (this) {
        DebtOperationState.PENDING -> R.string.debt_pending
        DebtOperationState.CONFIRMED -> R.string.debt_confirmed
        DebtOperationState.REJECTED -> R.string.debt_rejected
        DebtOperationState.STALE -> R.string.debt_stale
        DebtOperationState.CANCELLED -> R.string.debt_cancelled
    }

internal fun BuyoutState.labelRes(): Int =
    when (this) {
        BuyoutState.PROPOSED -> R.string.buyout_pending
        BuyoutState.ACCEPTED -> R.string.buyout_waiting_payment
        BuyoutState.PAYMENT_MARKED -> R.string.buyout_review_payment
        BuyoutState.PAYMENT_REJECTED -> R.string.buyout_payment_rejected
        BuyoutState.COMPLETED -> R.string.buyout_completed
        BuyoutState.REJECTED -> R.string.buyout_rejected
        BuyoutState.STALE -> R.string.buyout_stale
        BuyoutState.CANCELLED -> R.string.buyout_cancelled
    }

internal fun BuyoutAction.labelRes(): Int =
    when (this) {
        BuyoutAction.ACCEPT -> R.string.buyout_accept
        BuyoutAction.REJECT -> R.string.buyout_reject
        BuyoutAction.MARK_PAID -> R.string.buyout_paid
        BuyoutAction.REJECT_PAYMENT -> R.string.buyout_payment_missing
        BuyoutAction.CONFIRM_PAYMENT -> R.string.buyout_payment_received
    }

internal fun DebtIntent.labelRes(): Int =
    when (this) {
        DebtIntent.RecordRepayment -> R.string.debt_record_payment
        DebtIntent.RequestForgiveness -> R.string.debt_ask_forgiveness
        DebtIntent.Forgive -> R.string.debt_forgive
    }

internal fun SplitSelection.labelRes(): Int =
    when (this) {
        SplitSelection.Personal -> R.string.split_personal
        is SplitSelection.Equal -> R.string.lot_accounting_equal
        SplitSelection.ByConsumption -> R.string.split_by_consumption
    }
