package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtDetails
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.DebtRequestFilter
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.RequestDecision

/** Подтвержденные балансы, детализация и долговые команды */
interface LedgerRepository {
    /** Наблюдает страницу ненулевых пар группы */
    fun observeDebts(
        groupId: GroupId,
        page: PageRequest,
    ): Flow<ReadState<Page<DebtPair>>>

    /** Наблюдает баланс всей пары и страницу начислений */
    fun observeDebtDetails(
        groupId: GroupId,
        other: UserId,
        page: PageRequest,
    ): Flow<ReadState<DebtDetails>>

    /** Наблюдает страницу возвратов и прощений по фильтру */
    fun observeRequests(
        groupId: GroupId,
        filter: DebtRequestFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<DebtOperation>>>

    /** Наблюдает карточку операции с распределениями и балансом */
    fun observeRequest(
        groupId: GroupId,
        id: DebtOperationId,
    ): Flow<ReadState<DebtOperationResult>>

    /** Проверяет соответствие текущей сессии контексту и стороне выбранного намерения перед отправкой */
    suspend fun submit(
        groupId: GroupId,
        intent: DebtIntent,
        terms: DebtTerms,
        context: CommandContext,
    ): Outcome<DebtOperationResult>

    /** Передает решение, версию и причину серверу */
    suspend fun decide(
        groupId: GroupId,
        target: DebtDecisionTarget,
        decision: RequestDecision,
        reason: String?,
        context: CommandContext,
    ): Outcome<DebtOperationResult>
}
