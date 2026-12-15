package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.CommandContext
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

/** Снимки предложений выкупа и команды его сторон */
interface BuyoutRepository {
    /** Наблюдает страницу предложений в серверном порядке */
    fun observeRequests(
        groupId: GroupId,
        page: PageRequest,
    ): Flow<ReadState<Page<Buyout>>>

    /** Наблюдает предложение и его текущую версию */
    fun observeRequest(
        groupId: GroupId,
        id: BuyoutId,
    ): Flow<ReadState<Buyout>>

    /** Отправляет предложение на весь согласованный остаток */
    suspend fun propose(
        groupId: GroupId,
        input: BuyoutProposal,
        context: CommandContext,
    ): Outcome<Buyout>

    /** Передает серверу действие и версию предложения из [target] */
    suspend fun act(
        groupId: GroupId,
        target: BuyoutTarget,
        action: BuyoutAction,
        context: CommandContext,
    ): Outcome<BuyoutResult>
}
