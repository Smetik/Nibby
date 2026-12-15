package ru.ngknn.nibby.domain.usecase.finance

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.finance.DebtDetails
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает баланс пары и страницу подтвержденных начислений */
class GetDebtDetailsUseCase(
    private val repository: LedgerRepository,
) {
    /** Читает полный баланс с [other] вместе со страницей начислений [page] */
    operator fun invoke(
        groupId: GroupId,
        other: UserId,
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<DebtDetails>> = observePage(page) { repository.observeDebtDetails(groupId, other, page) }
}
