package ru.ngknn.nibby.presentation.inventory

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.presentation.navigation.GroupGraph
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import javax.inject.Inject

/** Наблюдает запасы одной группы и применяет поиск к подтвержденному снимку */
@HiltViewModel
internal class InventoryViewModel(
    private val savedState: SavedStateHandle,
    private val getInventory: GetInventoryUseCase,
    private val groupId: GroupId?,
) : ViewModel() {
    @Inject
    constructor(savedState: SavedStateHandle, getInventory: GetInventoryUseCase) :
        this(savedState, getInventory, savedState.toRoute<GroupGraph>().groupId.groupIdOrNull())

    private var mode = InventoryMode.entries.find { it.name == savedState.get<String>("mode") } ?: InventoryMode.LIST
    private var filter = InventoryFilter.entries.find { it.name == savedState.get<String>("filter") } ?: InventoryFilter.ALL
    private var query = savedState.get<String>("query").orEmpty()
    private var items: List<LotItem>? = null
    private var reading: Job? = null
    private var refreshing = false
    private var stale = false
    private var problem: DomainError? = null
    private val mutableState = MutableStateFlow(InventoryUiState())
    val state = mutableState.asStateFlow()

    init {
        refresh()
    }

    /** Обновляет снимок или меняет локальные параметры его отображения */
    fun onAction(action: InventoryAction) {
        when (action) {
            is InventoryAction.ChangeMode -> {
                mode = action.mode
            }

            is InventoryAction.ChangeQuery -> {
                query = action.query
            }

            is InventoryAction.ChangeFilter -> {
                filter = action.filter
            }

            InventoryAction.ClearFilters -> {
                query = ""
                filter = InventoryFilter.ALL
            }

            InventoryAction.Refresh, InventoryAction.Retry -> {
                refresh()
                return
            }
        }
        savedState["mode"] = mode.name
        savedState["filter"] = filter.name
        savedState["query"] = query
        publish()
    }

    private fun refresh() {
        if (refreshing) return
        val id = groupId
        if (id == null) {
            problem = DomainError.Protocol()
            publish()
            return
        }
        reading?.cancel()
        refreshing = true
        publish()
        reading =
            viewModelScope.launch {
                getInventory.available(id).collect(::applyRead)
            }
    }

    private fun applyRead(result: ReadState<Page<PurchaseLot>>) {
        when (result) {
            ReadState.Loading -> {
                refreshing = true
            }

            is ReadState.Data -> {
                items =
                    result.snapshot.value.items
                        .mapNotNull(PurchaseLot::toItem)
                refreshing = result.staleReason == StaleReason.CHECKING
                stale = result.freshness == Freshness.STALE
                problem = result.refreshError
            }

            is ReadState.Unavailable -> {
                items = null
                refreshing = false
                stale = false
                problem = result.error
            }
        }
        publish()
    }

    private fun publish() {
        val stock = items
        val search = query.trim()
        val matches =
            stock.orEmpty().filter {
                it.name.contains(search, ignoreCase = true) &&
                    when (filter) {
                        InventoryFilter.ALL -> true
                        InventoryFilter.SHARED -> !it.isPersonal
                        InventoryFilter.PERSONAL -> it.isPersonal
                    }
            }
        val error = problem
        val content =
            when {
                stock == null -> if (error == null || refreshing) InventoryContent.Loading else InventoryContent.Error(error)
                stock.isEmpty() -> InventoryContent.NoStock
                matches.isEmpty() -> InventoryContent.NoMatches
                else -> InventoryContent.Content(matches)
            }
        mutableState.value = InventoryUiState(mode, query, filter, stock?.size, content, refreshing, stale, problem)
    }
}
