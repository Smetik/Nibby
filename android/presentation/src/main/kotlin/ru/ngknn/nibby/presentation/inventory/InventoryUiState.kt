package ru.ngknn.nibby.presentation.inventory

import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.SplitMode

internal enum class InventoryMode { LIST, SHELVES }

internal enum class InventoryFilter { ALL, SHARED, PERSONAL }

internal enum class LotAccounting { PERSONAL, EQUAL, BY_CONSUMPTION, GROUP }

internal data class LotItem(
    val id: LotId,
    val name: String,
    val remaining: Long,
    val unit: ProductUnit,
    val accounting: LotAccounting,
) {
    val isPersonal: Boolean get() = accounting == LotAccounting.PERSONAL
}

internal sealed interface InventoryContent {
    data object Loading : InventoryContent

    data class Content(
        val items: List<LotItem>,
    ) : InventoryContent

    data object NoStock : InventoryContent

    data object NoMatches : InventoryContent

    data class Error(
        val problem: DomainError,
    ) : InventoryContent
}

internal data class InventoryUiState(
    val mode: InventoryMode = InventoryMode.LIST,
    val query: String = "",
    val filter: InventoryFilter = InventoryFilter.ALL,
    val totalCount: Int? = null,
    val content: InventoryContent = InventoryContent.Loading,
    val refreshing: Boolean = true,
    val stale: Boolean = false,
    val problem: DomainError? = null,
)

internal sealed interface InventoryAction {
    data class ChangeMode(
        val mode: InventoryMode,
    ) : InventoryAction

    data class ChangeQuery(
        val query: String,
    ) : InventoryAction

    data class ChangeFilter(
        val filter: InventoryFilter,
    ) : InventoryAction

    data object ClearFilters : InventoryAction

    data object Refresh : InventoryAction

    data object Retry : InventoryAction
}

internal fun PurchaseLot.toItem(): LotItem? {
    val period = currentPeriod ?: return null
    if (period.remainingQuantity.value == 0L) return null
    val accounting =
        when (val owner = period.ownership) {
            Ownership.Group -> {
                LotAccounting.GROUP
            }

            is Ownership.User -> {
                when (owner.mode) {
                    SplitMode.PERSONAL -> LotAccounting.PERSONAL
                    SplitMode.EQUAL -> LotAccounting.EQUAL
                    SplitMode.BY_CONSUMPTION -> LotAccounting.BY_CONSUMPTION
                }
            }
        }
    return LotItem(id, name, period.remainingQuantity.value, unit, accounting)
}
