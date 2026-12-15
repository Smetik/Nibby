package ru.ngknn.nibby.domain.model.stock

import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.finance.Charge
import ru.ngknn.nibby.domain.model.hasValidText
import ru.ngknn.nibby.domain.model.immutableList
import java.time.Instant

/** Вид распоряжения остатком */
enum class DispositionKind { DISCARD, TAKE, GIVE_TO_GROUP }

/** Подтвержденное движение с сохраненными количеством и стоимостью */
sealed interface StockMovement {
    val id: StockOperationId
    val periodId: PeriodId
    val authorUserId: UserId
    val quantity: Quantity
    val cost: MoneyMinor
    val createdAt: Instant

    /** Исходное списание и ссылка на отмену, если она появилась в истории */
    data class Consumption(
        override val id: StockOperationId,
        override val periodId: PeriodId,
        override val authorUserId: UserId,
        override val quantity: Quantity,
        override val cost: MoneyMinor,
        override val createdAt: Instant,
        val cancellationId: StockOperationId?,
    ) : StockMovement {
        init {
            require(quantity.value > 0 && cancellationId != id)
        }
    }

    /** Отдельное событие отмены с точной восстановленной стоимостью */
    data class Cancellation(
        override val id: StockOperationId,
        override val periodId: PeriodId,
        override val authorUserId: UserId,
        override val quantity: Quantity,
        override val cost: MoneyMinor,
        override val createdAt: Instant,
        val consumptionId: StockOperationId,
        val reason: String,
    ) : StockMovement {
        init {
            require(quantity.value > 0 && consumptionId != id)
            require(reason.isNotBlank() && hasValidText(reason, 1..500))
        }
    }

    /** Распоряжение, для передачи группе содержит ссылку на новый период */
    data class Disposition(
        override val id: StockOperationId,
        override val periodId: PeriodId,
        override val authorUserId: UserId,
        override val quantity: Quantity,
        override val cost: MoneyMinor,
        override val createdAt: Instant,
        val kind: DispositionKind,
        val reason: String?,
        val targetPeriodId: PeriodId?,
    ) : StockMovement {
        init {
            require(quantity.value > 0)
            require((kind == DispositionKind.GIVE_TO_GROUP) == (targetPeriodId != null) && targetPeriodId != periodId)
        }
    }

    /** Движение выбытия старого остатка при выкупе */
    data class BuyoutTransfer(
        override val id: StockOperationId,
        override val periodId: PeriodId,
        override val authorUserId: UserId,
        override val quantity: Quantity,
        override val cost: MoneyMinor,
        override val createdAt: Instant,
        val targetPeriodId: PeriodId,
        val buyoutId: BuyoutId,
    ) : StockMovement {
        init {
            require(quantity.value > 0 && targetPeriodId != periodId)
        }
    }
}

/** Связь между исходным и целевым периодами одной партии */
data class TransferLink(
    val id: StockOperationId,
    val sourcePeriodId: PeriodId,
    val targetPeriodId: PeriodId,
) {
    init {
        require(sourcePeriodId != targetPeriodId)
    }
}

/** Снимок расхода, периода и созданных сервером начислений */
@ConsistentCopyVisibility
data class ConsumptionResult private constructor(
    val consumption: StockMovement.Consumption,
    val period: AccountingPeriod,
    val charges: List<Charge>,
    val asOf: Instant,
) {
    /** Фабрика результата списания */
    companion object {
        /** Копирует начисления и проверяет ссылки на списание и его период */
        fun create(
            consumption: StockMovement.Consumption,
            period: AccountingPeriod,
            charges: List<Charge>,
            asOf: Instant,
        ): ConsumptionResult {
            val snapshot = immutableList(charges)
            require(consumption.periodId == period.id)
            require(snapshot.all { it.periodId == period.id && it.consumptionId == consumption.id })
            return ConsumptionResult(consumption, period, snapshot, asOf)
        }
    }
}

/** Снимок отмены с восстановленным периодом и ссылками на отмененные записи */
@ConsistentCopyVisibility
data class CancellationResult private constructor(
    val cancellation: StockMovement.Cancellation,
    val period: AccountingPeriod,
    val voidedChargeIds: List<ChargeId>,
    val reversedOffsetIds: List<OffsetId>,
    val asOf: Instant,
) {
    /** Фабрика результата отмены */
    companion object {
        /** Копирует серверные связи и проверяет период отмененного движения */
        fun create(
            cancellation: StockMovement.Cancellation,
            period: AccountingPeriod,
            voidedChargeIds: List<ChargeId>,
            reversedOffsetIds: List<OffsetId>,
            asOf: Instant,
        ): CancellationResult {
            require(cancellation.periodId == period.id)
            return CancellationResult(
                cancellation,
                period,
                immutableList(voidedChargeIds),
                immutableList(reversedOffsetIds),
                asOf,
            )
        }
    }
}

/** Снимок целевого периода при передаче, исходного периода при изъятии или выбрасывании */
data class DispositionResult(
    val disposition: StockMovement.Disposition,
    val period: AccountingPeriod,
    val transfer: TransferLink?,
    val asOf: Instant,
) {
    init {
        if (transfer == null) {
            require(disposition.targetPeriodId == null && period.id == disposition.periodId)
        } else {
            require(transfer.id == disposition.id && transfer.sourcePeriodId == disposition.periodId)
            require(transfer.targetPeriodId == disposition.targetPeriodId && period.id == transfer.targetPeriodId)
            require(period.ownership == Ownership.Group)
        }
    }
}
