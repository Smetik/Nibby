package ru.ngknn.nibby.domain.model.stock

import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.immutableList
import java.time.Instant
import java.time.LocalDate

/** Статус партии покупки */
enum class PurchaseState { ACTIVE, DELETED }

/** Статус учетного периода партии */
enum class PeriodState { ACTIVE, CLOSED, VOID }

/** Вид принадлежности остатка */
enum class OwnerKind { USER, GROUP }

/** Режим учета стоимости в периоде владельца */
enum class SplitMode { PERSONAL, EQUAL, BY_CONSUMPTION }

/** Подтвержденная доля участника с серверным порядком округления */
data class SplitShare(
    val userId: UserId,
    val amount: MoneyMinor,
    val roundingOrder: Int,
) {
    init {
        require(roundingOrder >= 0)
    }
}

/** Владелец и правила учета остатка */
sealed interface Ownership {
    /** Остаток участника и сохраненные доли режима EQUAL */
    @ConsistentCopyVisibility
    data class User private constructor(
        val userId: UserId,
        val mode: SplitMode,
        val shares: List<SplitShare>,
    ) : Ownership {
        /** Фабрика снимка владельца */
        companion object {
            /** Копирует доли и проверяет, что их состав соответствует режиму */
            fun create(
                userId: UserId,
                mode: SplitMode,
                shares: List<SplitShare> = emptyList(),
            ): User {
                val snapshot = immutableList(shares)
                require((mode == SplitMode.EQUAL) == snapshot.isNotEmpty())
                require(snapshot.map { it.userId }.toSet().size == snapshot.size)
                return User(userId, mode, snapshot)
            }
        }
    }

    /** Бесплатный остаток в общем доступе */
    data object Group : Ownership
}

/** Подтвержденный период владения с остатком и его сохраненной стоимостью */
@ConsistentCopyVisibility
data class AccountingPeriod private constructor(
    val id: PeriodId,
    val lotId: LotId,
    val ownership: Ownership,
    val baseQuantity: Quantity,
    val baseCost: MoneyMinor,
    val remainingQuantity: Quantity,
    val remainingCost: MoneyMinor,
    val state: PeriodState,
    val openedAt: Instant,
    val closedAt: Instant?,
) {
    /** Фабрика проверенного учетного периода */
    companion object {
        /** Проверяет остатки, статус и целостность серверных долей */
        fun create(
            id: PeriodId,
            lotId: LotId,
            ownership: Ownership,
            baseQuantity: Quantity,
            baseCost: MoneyMinor,
            remainingQuantity: Quantity,
            remainingCost: MoneyMinor,
            state: PeriodState,
            openedAt: Instant,
            closedAt: Instant?,
        ): AccountingPeriod {
            require(baseQuantity.value > 0 && remainingQuantity.value <= baseQuantity.value)
            require(remainingCost.value <= baseCost.value)
            if (state == PeriodState.ACTIVE) {
                require(closedAt == null)
            } else {
                require(closedAt != null && closedAt >= openedAt)
                require(remainingQuantity.value == 0L && remainingCost.value == 0L)
            }
            when (ownership) {
                Ownership.Group -> {
                    require(baseCost.value == 0L)
                }

                is Ownership.User -> {
                    if (ownership.mode == SplitMode.EQUAL) {
                        var unaccounted = baseCost.value
                        for (share in ownership.shares) {
                            require(share.amount.value <= unaccounted)
                            unaccounted -= share.amount.value
                        }
                        require(unaccounted == 0L)
                    }
                }
            }
            return AccountingPeriod(
                id,
                lotId,
                ownership,
                baseQuantity,
                baseCost,
                remainingQuantity,
                remainingCost,
                state,
                openedAt,
                closedAt,
            )
        }
    }
}

/** Отдельная партия с исходным плательщиком, автором и текущим периодом */
@ConsistentCopyVisibility
data class PurchaseLot private constructor(
    val id: LotId,
    val groupId: GroupId,
    val name: String,
    val unit: ProductUnit,
    val barcode: Barcode?,
    val initialQuantity: Quantity,
    val initialCost: MoneyMinor,
    val purchaseDate: LocalDate,
    val payerUserId: UserId,
    val authorUserId: UserId,
    val state: PurchaseState,
    val version: ResourceVersion,
    val currentPeriod: AccountingPeriod?,
    val createdAt: Instant,
) {
    /** Фабрика проверенного снимка партии */
    companion object {
        /** Проверяет, что активный период принадлежит партии и присутствует только у активной партии */
        fun create(
            id: LotId,
            groupId: GroupId,
            name: String,
            unit: ProductUnit,
            barcode: Barcode?,
            initialQuantity: Quantity,
            initialCost: MoneyMinor,
            purchaseDate: LocalDate,
            payerUserId: UserId,
            authorUserId: UserId,
            state: PurchaseState,
            version: ResourceVersion,
            currentPeriod: AccountingPeriod?,
            createdAt: Instant,
        ): PurchaseLot {
            require(initialQuantity.value > 0)
            require((state == PurchaseState.ACTIVE) == (currentPeriod != null))
            require(currentPeriod == null || (currentPeriod.lotId == id && currentPeriod.state == PeriodState.ACTIVE))
            return PurchaseLot(
                id,
                groupId,
                name,
                unit,
                barcode,
                initialQuantity,
                initialCost,
                purchaseDate,
                payerUserId,
                authorUserId,
                state,
                version,
                currentPeriod,
                createdAt,
            )
        }
    }
}
