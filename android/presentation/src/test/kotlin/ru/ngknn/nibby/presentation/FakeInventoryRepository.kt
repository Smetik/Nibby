package ru.ngknn.nibby.presentation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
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
import ru.ngknn.nibby.domain.repository.InventoryRepository

internal class FakeInventoryRepository : InventoryRepository {
    val stock = MutableStateFlow<ReadState<Page<PurchaseLot>>>(ReadState.Loading)
    val requests = mutableListOf<GroupId>()

    override fun observeAvailableLots(groupId: GroupId): Flow<ReadState<Page<PurchaseLot>>> =
        flow {
            requests += groupId
            emitAll(stock)
        }

    override fun observeLots(
        groupId: GroupId,
        filter: InventoryFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<PurchaseLot>>> = error("Unexpected call")

    override fun observeLot(
        groupId: GroupId,
        lotId: LotId,
    ): Flow<ReadState<PurchaseLot>> = error("Unexpected call")

    override suspend fun dispose(
        groupId: GroupId,
        input: DispositionInput,
        context: CommandContext,
    ): Outcome<DispositionResult> = error("Unexpected call")
}
