package ru.ngknn.nibby.domain.model.finance

import ru.ngknn.nibby.domain.model.AllocationId
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.immutableList
import ru.ngknn.nibby.domain.model.stock.SplitMode
import java.time.Instant
import java.time.LocalDate

/** Начисление с подтвержденными сервером суммами и источником */
data class Charge(
    val id: ChargeId,
    val periodId: PeriodId,
    val consumptionId: StockOperationId?,
    val debtorUserId: UserId,
    val creditorUserId: UserId,
    val amount: MoneyMinor,
    val settled: MoneyMinor,
    val offset: MoneyMinor,
    val outstanding: MoneyMinor,
    val sequence: Long,
    val voided: Boolean,
    val createdAt: Instant,
) {
    init {
        require(debtorUserId != creditorUserId)
        require(amount.value > 0 && sequence > 0)
    }
}

/** Итоговый долг между двумя пользователями после взаимозачета */
@ConsistentCopyVisibility
data class DebtPair private constructor(
    val firstUserId: UserId,
    val secondUserId: UserId,
    val debtorUserId: UserId?,
    val creditorUserId: UserId?,
    val amount: MoneyMinor,
) {
    /** Фабрика проверенного баланса */
    companion object {
        /** Проверяет согласованность направления и суммы долга */
        fun create(
            firstUserId: UserId,
            secondUserId: UserId,
            debtorUserId: UserId?,
            creditorUserId: UserId?,
            amount: MoneyMinor,
        ): DebtPair {
            require(firstUserId != secondUserId)
            if (amount.value == 0L) {
                require(debtorUserId == null && creditorUserId == null)
            } else {
                require(
                    (debtorUserId == firstUserId && creditorUserId == secondUserId) ||
                        (debtorUserId == secondUserId && creditorUserId == firstUserId),
                )
            }
            return DebtPair(firstUserId, secondUserId, debtorUserId, creditorUserId, amount)
        }
    }
}

/** Связь погашения с начислением в порядке FIFO */
data class SettlementAllocation(
    val id: AllocationId,
    val chargeId: ChargeId,
    val debtOperationId: DebtOperationId,
    val amount: MoneyMinor,
    val position: Int,
) {
    init {
        require(amount.value > 0 && position >= 0)
    }
}

/** Встречный зачет с возможной ссылкой на событие отмены */
data class Offset(
    val id: OffsetId,
    val firstChargeId: ChargeId,
    val secondChargeId: ChargeId,
    val amount: MoneyMinor,
    val sequence: Long,
    val reversedByEventId: HistoryEventId?,
) {
    init {
        require(firstChargeId != secondChargeId && amount.value > 0 && sequence > 0)
    }
}

/** Сведения о покупке, из которой возникло начисление */
data class ChargeSource(
    val lotId: LotId,
    val name: String,
    val purchaseDate: LocalDate,
    val mode: SplitMode,
)

/** Подтвержденное погашение и его исходная долговая операция */
data class DebtSettlement(
    val allocation: SettlementAllocation,
    val operation: DebtOperation,
) {
    init {
        require(allocation.debtOperationId == operation.id && operation.state == DebtOperationState.CONFIRMED)
    }
}

/** Зачет, встречное начисление и его источник */
data class DebtOffset(
    val offset: Offset,
    val counterCharge: Charge,
    val counterSource: ChargeSource,
) {
    init {
        require(counterCharge.id == offset.firstChargeId || counterCharge.id == offset.secondChargeId)
    }
}

/** Начисление с источником и сохраненными связями */
@ConsistentCopyVisibility
data class ChargeDetail private constructor(
    val charge: Charge,
    val source: ChargeSource,
    val settlements: List<DebtSettlement>,
    val offsets: List<DebtOffset>,
) {
    /** Фабрика детализации начисления */
    companion object {
        /** Копирует связи и проверяет их принадлежность начислению */
        fun create(
            charge: Charge,
            source: ChargeSource,
            settlements: List<DebtSettlement>,
            offsets: List<DebtOffset>,
        ): ChargeDetail {
            val settlementSnapshot = immutableList(settlements)
            val offsetSnapshot = immutableList(offsets)
            require(settlementSnapshot.all { it.allocation.chargeId == charge.id })
            require(
                offsetSnapshot.all {
                    it.counterCharge.id != charge.id &&
                        (it.offset.firstChargeId == charge.id || it.offset.secondChargeId == charge.id)
                },
            )
            return ChargeDetail(charge, source, settlementSnapshot, offsetSnapshot)
        }
    }
}

/** Баланс всей пары и одна страница ее начислений */
data class DebtDetails(
    val balance: DebtPair,
    val charges: Page<ChargeDetail>,
)
