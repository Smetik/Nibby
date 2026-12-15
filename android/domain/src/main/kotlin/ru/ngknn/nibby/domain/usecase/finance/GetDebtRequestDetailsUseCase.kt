package ru.ngknn.nibby.domain.usecase.finance

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Наблюдает карточку запроса с балансом и распределениями */
class GetDebtRequestDetailsUseCase(
    private val repository: LedgerRepository,
) {
    /** Наблюдает операцию [id] вместе с распределениями и балансом */
    operator fun invoke(
        groupId: GroupId,
        id: DebtOperationId,
    ): Flow<ReadState<DebtOperationResult>> = repository.observeRequest(groupId, id)
}
