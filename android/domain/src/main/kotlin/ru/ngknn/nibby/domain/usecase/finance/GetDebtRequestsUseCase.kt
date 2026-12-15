package ru.ngknn.nibby.domain.usecase.finance

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtRequestFilter
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает страницу долговых запросов по фильтру */
class GetDebtRequestsUseCase(
    private val repository: LedgerRepository,
) {
    /** Возвращает поток страницы запросов с примененным [filter] */
    operator fun invoke(
        groupId: GroupId,
        filter: DebtRequestFilter = DebtRequestFilter(),
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<DebtOperation>>> = observePage(page) { repository.observeRequests(groupId, filter, page) }
}
