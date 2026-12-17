package ru.ngknn.nibby.domain.model.stock

import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.immutableList
import java.time.LocalDate

/** Выбранный режим будущего периода */
sealed interface SplitSelection {
    /** Личный запас владельца */
    data object Personal : SplitSelection

    /** Распределение между выбранными участниками с сохранением порядка ввода */
    @ConsistentCopyVisibility
    data class Equal private constructor(
        val participantUserIds: List<UserId>,
    ) : SplitSelection {
        /** Фабрика выбора из формы */
        companion object {
            /** Фиксирует список для проверки состава в UseCase */
            fun create(participantUserIds: List<UserId>): Equal = Equal(immutableList(participantUserIds))
        }
    }

    /** Начисления при фактическом потреблении */
    data object ByConsumption : SplitSelection
}

/** Ввод новой покупки с обязательными датой и единицей */
data class NewPurchase(
    val name: String,
    val unit: ProductUnit,
    val barcode: Barcode?,
    val quantity: Quantity,
    val totalCost: MoneyMinor,
    val purchaseDate: LocalDate,
    val payerUserId: UserId,
    val split: SplitSelection,
)

/** Один вид правки покупки за команду */
sealed interface PurchaseChange {
    /** Правка метаданных с сохранением прежнего названия или даты при null */
    data class Metadata(
        val name: String? = null,
        val barcode: BarcodeChange = BarcodeChange.Keep,
        val purchaseDate: LocalDate? = null,
    ) : PurchaseChange

    /** Полные новые условия стоимости и количества */
    data class Financial(
        val quantity: Quantity,
        val totalCost: MoneyMinor,
        val split: SplitSelection,
    ) : PurchaseChange
}

/** Изменение штрихкода при правке */
sealed interface BarcodeChange {
    /** Сохранить прежнее значение и пропустить поле при отправке */
    data object Keep : BarcodeChange

    /** Записать новый код либо очистить поле явным null */
    data class Set(
        val value: Barcode?,
    ) : BarcodeChange
}

/** Количество для списания в выбранном периоде партии */
data class ConsumptionInput(
    val lotId: LotId,
    val periodId: PeriodId,
    val quantity: Quantity,
    val quote: ConsumptionQuote? = null,
)

/** Серверная оценка стоимости и встречного баланса в копейках */
data class ConsumptionQuote(
    val cost: MoneyMinor,
    val balanceBefore: Long,
    val balanceAfter: Long,
) {
    init {
        require(balanceBefore != Long.MIN_VALUE && balanceAfter != Long.MIN_VALUE)
    }
}

/** Выбранное списание и причина его отмены */
data class CancelConsumptionInput(
    val consumptionId: StockOperationId,
    val reason: String,
)

/** Распоряжение запасом выбранной партии и периода */
data class DispositionInput(
    val lotId: LotId,
    val periodId: PeriodId,
    val action: DispositionAction,
)

/** Действие с оставшимся запасом */
sealed interface DispositionAction {
    val reason: String?

    /** Выбрасывание указанного количества */
    data class Discard(
        val quantity: Quantity,
        override val reason: String? = null,
    ) : DispositionAction

    /** Изъятие владельцем всего текущего остатка */
    data class Take(
        override val reason: String? = null,
    ) : DispositionAction

    /** Бесплатная передача группе всего текущего остатка */
    data class GiveToGroup(
        override val reason: String? = null,
    ) : DispositionAction
}

/** Область выборки партий */
enum class StockScope { AVAILABLE, ALL }

/** Параметры выборки партий для одного запроса */
data class InventoryFilter(
    val stock: StockScope = StockScope.AVAILABLE,
    val search: String? = null,
    val ownerKind: OwnerKind? = null,
    val ownerUserId: UserId? = null,
    val mode: SplitMode? = null,
)
