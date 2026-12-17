package ru.ngknn.nibby.domain.usecase.stock

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.stock.InventoryFilter
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.validation.localValidation
import ru.ngknn.nibby.domain.validation.pageIssues
import ru.ngknn.nibby.domain.validation.textIssue

/** Наблюдает страницу отдельных партий по фильтру */
class GetInventoryUseCase(
    private val repository: InventoryRepository,
) {
    /** Наблюдает все доступные партии и обновляет снимок при новой подписке */
    fun available(groupId: GroupId): Flow<ReadState<Page<PurchaseLot>>> = repository.observeAvailableLots(groupId)

    /** Проверяет [filter] и [page], затем наблюдает снимок одной страницы партий */
    operator fun invoke(
        groupId: GroupId,
        filter: InventoryFilter = InventoryFilter(),
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<PurchaseLot>>> {
        val search = filter.search?.trim()?.takeIf(String::isNotEmpty)
        val issues = pageIssues(page) + listOfNotNull(search?.let { textIssue(it, "search", 1..160) })
        return if (issues.isEmpty()) {
            repository.observeLots(groupId, filter.copy(search = search), page)
        } else {
            flowOf(ReadState.Unavailable(localValidation(issues)))
        }
    }
}
