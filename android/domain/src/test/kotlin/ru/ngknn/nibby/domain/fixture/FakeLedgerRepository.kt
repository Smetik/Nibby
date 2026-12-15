package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.DomainError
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
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeLedgerRepository : LedgerRepository {
    val calls = Calls()
    var debtsFlow: Flow<ReadState<Page<DebtPair>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var debtDetailsFlow: Flow<ReadState<DebtDetails>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var requestsFlow: Flow<ReadState<Page<DebtOperation>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var requestFlow: Flow<ReadState<DebtOperationResult>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var submitResult: Outcome<DebtOperationResult> = Outcome.Failure(DomainError.Offline)
    var decideResult: Outcome<DebtOperationResult> = Outcome.Failure(DomainError.Offline)

    override fun observeDebts(
        groupId: GroupId,
        page: PageRequest,
    ): Flow<ReadState<Page<DebtPair>>> {
        calls.record("observeDebts", groupId, page)
        return debtsFlow
    }

    override fun observeDebtDetails(
        groupId: GroupId,
        other: UserId,
        page: PageRequest,
    ): Flow<ReadState<DebtDetails>> {
        calls.record("observeDebtDetails", groupId, other, page)
        return debtDetailsFlow
    }

    override fun observeRequests(
        groupId: GroupId,
        filter: DebtRequestFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<DebtOperation>>> {
        calls.record("observeRequests", groupId, filter, page)
        return requestsFlow
    }

    override fun observeRequest(
        groupId: GroupId,
        id: DebtOperationId,
    ): Flow<ReadState<DebtOperationResult>> {
        calls.record("observeRequest", groupId, id)
        return requestFlow
    }

    override suspend fun submit(
        groupId: GroupId,
        intent: DebtIntent,
        terms: DebtTerms,
        context: CommandContext,
    ): Outcome<DebtOperationResult> {
        calls.record("submit", groupId, intent, terms, context)
        return submitResult
    }

    override suspend fun decide(
        groupId: GroupId,
        target: DebtDecisionTarget,
        decision: RequestDecision,
        reason: String?,
        context: CommandContext,
    ): Outcome<DebtOperationResult> {
        calls.record("decide", groupId, target, decision, reason, context)
        return decideResult
    }
}
