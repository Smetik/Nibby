package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.DispositionResult
import ru.ngknn.nibby.domain.model.stock.InventoryFilter
import ru.ngknn.nibby.domain.model.stock.PurchaseLot

/** Снимки партий и распоряжение доступным остатком */
interface InventoryRepository {
    /** Наблюдает целый снимок доступных партий группы */
    fun observeAvailableLots(groupId: GroupId): Flow<ReadState<Page<PurchaseLot>>>

    /** Наблюдает страницу партий по фильтру с серверным порядком */
    fun observeLots(
        groupId: GroupId,
        filter: InventoryFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<PurchaseLot>>>

    /** Наблюдает карточку партии в заданной группе */
    fun observeLot(
        groupId: GroupId,
        lotId: LotId,
    ): Flow<ReadState<PurchaseLot>>

    /** Распоряжается запасом выбранного периода по подтверждению сервера */
    suspend fun dispose(
        groupId: GroupId,
        input: DispositionInput,
        context: CommandContext,
    ): Outcome<DispositionResult>
}
