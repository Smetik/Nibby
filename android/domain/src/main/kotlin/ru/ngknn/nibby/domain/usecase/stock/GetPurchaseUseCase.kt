package ru.ngknn.nibby.domain.usecase.stock

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.repository.InventoryRepository

/** Наблюдает карточку партии с текущим периодом и версией */
class GetPurchaseUseCase(
    private val repository: InventoryRepository,
) {
    /** Возвращает поток карточки [lotId] в пределах [groupId] */
    operator fun invoke(
        groupId: GroupId,
        lotId: LotId,
    ): Flow<ReadState<PurchaseLot>> = repository.observeLot(groupId, lotId)
}
