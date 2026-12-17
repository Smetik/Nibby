package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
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
import ru.ngknn.nibby.domain.repository.InventoryRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeInventoryRepository : InventoryRepository {
    val calls = Calls()
    var lotsFlow: Flow<ReadState<Page<PurchaseLot>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var lotFlow: Flow<ReadState<PurchaseLot>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var disposeResult: Outcome<DispositionResult> = Outcome.Failure(DomainError.Offline)

    override fun observeAvailableLots(groupId: GroupId): Flow<ReadState<Page<PurchaseLot>>> = lotsFlow

    override fun observeLots(
        groupId: GroupId,
        filter: InventoryFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<PurchaseLot>>> {
        calls.record("observeLots", groupId, filter, page)
        return lotsFlow
    }

    override fun observeLot(
        groupId: GroupId,
        lotId: LotId,
    ): Flow<ReadState<PurchaseLot>> {
        calls.record("observeLot", groupId, lotId)
        return lotFlow
    }

    override suspend fun dispose(
        groupId: GroupId,
        input: DispositionInput,
        context: CommandContext,
    ): Outcome<DispositionResult> {
        calls.record("dispose", groupId, input, context)
        return disposeResult
    }
}
