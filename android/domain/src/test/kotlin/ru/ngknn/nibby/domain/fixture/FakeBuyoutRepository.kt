package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.repository.BuyoutRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeBuyoutRepository : BuyoutRepository {
    val calls = Calls()
    var requestsFlow: Flow<ReadState<Page<Buyout>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var requestFlow: Flow<ReadState<Buyout>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var proposeResult: Outcome<Buyout> = Outcome.Failure(DomainError.Offline)
    var actResult: Outcome<BuyoutResult> = Outcome.Failure(DomainError.Offline)

    override fun observeRequests(
        groupId: GroupId,
        page: PageRequest,
    ): Flow<ReadState<Page<Buyout>>> {
        calls.record("observeRequests", groupId, page)
        return requestsFlow
    }

    override fun observeRequest(
        groupId: GroupId,
        id: BuyoutId,
    ): Flow<ReadState<Buyout>> {
        calls.record("observeRequest", groupId, id)
        return requestFlow
    }

    override suspend fun propose(
        groupId: GroupId,
        input: BuyoutProposal,
        context: CommandContext,
    ): Outcome<Buyout> {
        calls.record("propose", groupId, input, context)
        return proposeResult
    }

    override suspend fun act(
        groupId: GroupId,
        target: BuyoutTarget,
        action: BuyoutAction,
        context: CommandContext,
    ): Outcome<BuyoutResult> {
        calls.record("act", groupId, target, action, context)
        return actResult
    }
}
