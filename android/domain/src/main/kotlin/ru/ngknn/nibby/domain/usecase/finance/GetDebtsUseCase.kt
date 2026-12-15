package ru.ngknn.nibby.domain.usecase.finance

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает страницу серверных балансов группы */
class GetDebtsUseCase(
    private val repository: LedgerRepository,
) {
    /** Возвращает поток страницы [page] с подтвержденными балансами */
    operator fun invoke(
        groupId: GroupId,
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<DebtPair>>> = observePage(page) { repository.observeDebts(groupId, page) }
}
