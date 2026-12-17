package ru.ngknn.nibby.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitShare
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.presentation.inventory.InventoryAction
import ru.ngknn.nibby.presentation.inventory.InventoryContent
import ru.ngknn.nibby.presentation.inventory.InventoryFilter
import ru.ngknn.nibby.presentation.inventory.InventoryMode
import ru.ngknn.nibby.presentation.inventory.InventoryViewModel
import ru.ngknn.nibby.presentation.inventory.LotAccounting
import ru.ngknn.nibby.presentation.inventory.toItem

@OptIn(ExperimentalCoroutinesApi::class)
class InventoryViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val repository = FakeInventoryRepository()
    private val savedState = SavedStateHandle()
    private lateinit var model: InventoryViewModel

    @Before
    fun start() {
        model = InventoryViewModel(savedState, GetInventoryUseCase(repository), firstGroup.id)
    }

    @After
    fun clear() = model.viewModelScope.cancel()

    @Test
    fun loadsEmptySnapshotAndKeepsItDuringOfflineRetry() =
        runTest {
            assertEquals(InventoryContent.Loading, model.state.value.content)
            repository.stock.value = snapshot(emptyList())
            runCurrent()
            assertEquals(InventoryContent.NoStock, model.state.value.content)
            assertFalse(model.state.value.stale)

            repository.stock.value = snapshot(emptyList(), StaleReason.OFFLINE, DomainError.Offline)
            runCurrent()
            assertEquals(0, model.state.value.totalCount)
            assertTrue(model.state.value.stale)

            repository.stock.value = ReadState.Loading
            model.onAction(InventoryAction.Retry)
            model.onAction(InventoryAction.Refresh)
            runCurrent()
            assertEquals(2, repository.requests.size)
            assertEquals(InventoryContent.NoStock, model.state.value.content)

            repository.stock.value = snapshot(listOf(lot(4)))
            runCurrent()
            assertEquals(900L, (model.state.value.content as InventoryContent.Content).items.single().remaining)
            assertFalse(model.state.value.stale)
        }

    @Test
    fun showsErrorWithoutCacheAndHidesStockAfterAccessLoss() =
        runTest {
            repository.stock.value = ReadState.Unavailable(DomainError.Timeout)
            runCurrent()
            assertEquals(InventoryContent.Error(DomainError.Timeout), model.state.value.content)
            model.onAction(InventoryAction.Retry)
            repository.stock.value = snapshot(listOf(lot(4)), StaleReason.REFRESH_FAILED, DomainError.ServerFailure())
            runCurrent()
            assertTrue(model.state.value.stale)
            assertTrue(model.state.value.content is InventoryContent.Content)
            repository.stock.value = ReadState.Unavailable(DomainError.Forbidden())
            runCurrent()
            assertEquals(InventoryContent.Error(DomainError.Forbidden()), model.state.value.content)
        }

    @Test
    fun filtersDistinctLotsLocallyAndRestoresViewParameters() =
        runTest {
            val personal = lot(4)
            val shared = lot(5, Ownership.Group)
            repository.stock.value = snapshot(listOf(personal, shared, lot(6, remaining = 0)))
            runCurrent()
            assertEquals(2, model.state.value.totalCount)
            model.onAction(InventoryAction.ChangeFilter(InventoryFilter.SHARED))
            model.onAction(InventoryAction.ChangeQuery("  молО  "))
            model.onAction(InventoryAction.ChangeMode(InventoryMode.SHELVES))
            val state = model.state.value
            assertEquals(shared.id, (state.content as InventoryContent.Content).items.single().id)
            assertEquals(1, repository.requests.size)

            val restored = InventoryViewModel(savedState, GetInventoryUseCase(repository), firstGroup.id)
            try {
                runCurrent()
                assertEquals(state, restored.state.value)
            } finally {
                restored.viewModelScope.cancel()
            }
            model.onAction(InventoryAction.ChangeQuery("Хлеб"))
            assertEquals(InventoryContent.NoMatches, model.state.value.content)
            model.onAction(InventoryAction.ClearFilters)
            assertEquals(2, (model.state.value.content as InventoryContent.Content).items.size)
        }

    @Test
    fun classifiesCurrentPeriodSeparatelyFromOriginalPayer() {
        val equal = Ownership.User.create(account.id, SplitMode.EQUAL, listOf(SplitShare(account.id, MoneyMinor(0), 0)))
        val consumption = Ownership.User.create(account.id, SplitMode.BY_CONSUMPTION)
        assertEquals(LotAccounting.EQUAL, lot(4, equal).toItem()?.accounting)
        assertEquals(LotAccounting.BY_CONSUMPTION, lot(5, consumption).toItem()?.accounting)
        assertEquals(LotAccounting.GROUP, lot(6, Ownership.Group).toItem()?.accounting)
        assertEquals(LotAccounting.PERSONAL, lot(7).toItem()?.accounting)
    }
}
