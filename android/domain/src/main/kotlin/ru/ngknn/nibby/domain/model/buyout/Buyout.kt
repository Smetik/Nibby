package ru.ngknn.nibby.domain.model.buyout

import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.TransferLink
import java.time.Instant

/** Серверный статус предложения выкупа */
enum class BuyoutState {
    PROPOSED,
    ACCEPTED,
    PAYMENT_MARKED,
    PAYMENT_REJECTED,
    COMPLETED,
    REJECTED,
    STALE,
    CANCELLED,
}

/** Предложение выкупа всего согласованного остатка */
@ConsistentCopyVisibility
data class Buyout private constructor(
    val id: BuyoutId,
    val groupId: GroupId,
    val sourcePeriodId: PeriodId,
    val sellerUserId: UserId,
    val buyerUserId: UserId,
    val agreedQuantity: Quantity,
    val price: MoneyMinor,
    val newSplit: SplitSelection,
    val state: BuyoutState,
    val version: ResourceVersion,
    val transferId: StockOperationId?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val productName: String?,
    val productUnit: ProductUnit?,
) {
    /** Фабрика проверенного предложения */
    companion object {
        /** Проверяет стороны, состав EQUAL и связь завершенного выкупа с передачей */
        fun create(
            id: BuyoutId,
            groupId: GroupId,
            sourcePeriodId: PeriodId,
            sellerUserId: UserId,
            buyerUserId: UserId,
            agreedQuantity: Quantity,
            price: MoneyMinor,
            newSplit: SplitSelection,
            state: BuyoutState,
            version: ResourceVersion,
            transferId: StockOperationId?,
            createdAt: Instant,
            updatedAt: Instant,
            productName: String? = null,
            productUnit: ProductUnit? = null,
        ): Buyout {
            require(sellerUserId != buyerUserId && agreedQuantity.value > 0 && updatedAt >= createdAt)
            require((state == BuyoutState.COMPLETED) == (transferId != null))
            if (newSplit is SplitSelection.Equal) {
                val participants = newSplit.participantUserIds
                require(participants.isNotEmpty() && participants.toSet().size == participants.size)
            }
            return Buyout(
                id,
                groupId,
                sourcePeriodId,
                sellerUserId,
                buyerUserId,
                agreedQuantity,
                price,
                newSplit,
                state,
                version,
                transferId,
                createdAt,
                updatedAt,
                productName,
                productUnit,
            )
        }
    }
}

/** Передача с отдельной стоимостью прежнего остатка и ценой выкупа */
data class BuyoutTransferDetails(
    val link: TransferLink,
    val buyoutId: BuyoutId,
    val quantity: Quantity,
    val sourceCost: MoneyMinor,
    val price: MoneyMinor,
    val createdAt: Instant,
) {
    init {
        require(quantity.value > 0)
    }
}

/** Квитанция действия по выкупу с исходным временем ответа */
data class BuyoutResult(
    val buyout: Buyout,
    val transfer: BuyoutTransferDetails?,
    val period: AccountingPeriod?,
    val asOf: Instant,
) {
    init {
        if (buyout.state == BuyoutState.COMPLETED) {
            require(transfer != null && period != null)
            require(transfer.buyoutId == buyout.id && transfer.link.id == buyout.transferId)
            require(transfer.link.sourcePeriodId == buyout.sourcePeriodId && transfer.link.targetPeriodId == period.id)
            require((period.ownership as? Ownership.User)?.userId == buyout.buyerUserId)
        } else {
            require(transfer == null && period == null)
        }
    }
}

/** Условия предложения для всего показанного остатка */
data class BuyoutProposal(
    val lotId: LotId,
    val sourcePeriodId: PeriodId,
    val expectedOwnerUserId: UserId,
    val expectedRemainingQuantity: Quantity,
    val price: MoneyMinor,
    val newSplit: SplitSelection,
)

/** Идентификатор предложения и версия для действия */
data class BuyoutTarget(
    val id: BuyoutId,
    val expectedVersion: ResourceVersion,
)

/** Первое решение продавца по предложению */
enum class ProposalDecision { ACCEPT, REJECT }

/** Действие стороны по предложению или оплате */
enum class BuyoutAction { ACCEPT, REJECT, MARK_PAID, REJECT_PAYMENT, CONFIRM_PAYMENT }
