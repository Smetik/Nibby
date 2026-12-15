package ru.ngknn.nibby.data.repository

import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.mapper.toDto
import ru.ngknn.nibby.data.remote.api.BuyoutsApi
import ru.ngknn.nibby.data.remote.api.DebtsApi
import ru.ngknn.nibby.data.remote.api.HistoryApi
import ru.ngknn.nibby.data.remote.dto.BuyoutActionDto
import ru.ngknn.nibby.data.remote.dto.DebtDecisionDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationCreateDto
import ru.ngknn.nibby.data.remote.http.ConflictType
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.DebtRequestFilter
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.repository.HistoryRepository
import ru.ngknn.nibby.domain.repository.LedgerRepository
import javax.inject.Inject

/** Читает балансы и передает серверу решение по долгу */
internal class NetworkLedgerRepository
    @Inject
    constructor(
        private val api: DebtsApi,
        private val data: RemoteData,
    ) : LedgerRepository {
        override fun observeDebts(
            groupId: GroupId,
            page: PageRequest,
        ) = data.observe(
            ReadQuery(ReadArea.LEDGER, "debts", groupId, page = page),
            groupAccess = true,
            asOf = Page<DebtPair>::asOf,
            call = { api.debts(it, groupId.wire, page.limit, page.offset) },
        ) { dto -> dto.toDomain(page) { it.toDomain() } }

        override fun observeDebtDetails(
            groupId: GroupId,
            other: UserId,
            page: PageRequest,
        ) = data.observe(
            ReadQuery(ReadArea.LEDGER, "debt", groupId, listOf(other), page),
            asOf = { it.charges.asOf },
            call = { api.debt(it, groupId.wire, other.wire, page.limit, page.offset) },
        ) { dto ->
            dto.toDomain(page).also { require(other == it.balance.firstUserId || other == it.balance.secondUserId) }
        }

        override fun observeRequests(
            groupId: GroupId,
            filter: DebtRequestFilter,
            page: PageRequest,
        ) = data.observe(
            ReadQuery(ReadArea.LEDGER, "debtOperations", groupId, listOf(filter), page),
            groupAccess = true,
            asOf = Page<DebtOperation>::asOf,
            call = {
                api.operations(it, groupId.wire, page.limit, page.offset, filter.otherUserId?.wire, filter.kind?.name, filter.state?.name)
            },
        ) { dto -> dto.toDomain(page) { it.toDomain().also { operation -> require(operation.groupId == groupId) } } }

        override fun observeRequest(
            groupId: GroupId,
            id: DebtOperationId,
        ) = data.observe(
            ReadQuery(ReadArea.LEDGER, "debtOperation", groupId, listOf(id)),
            asOf = DebtOperationResult::asOf,
            call = { api.operation(it, groupId.wire, id.value.toString()) },
        ) { it.toDomain().also { result -> require(result.operation.groupId == groupId && result.operation.id == id) } }

        override suspend fun submit(
            groupId: GroupId,
            intent: DebtIntent,
            terms: DebtTerms,
            context: CommandContext,
        ): Outcome<DebtOperationResult> {
            val author = if (intent == DebtIntent.Forgive) terms.creditorUserId else terms.debtorUserId
            if (context.accountId != author) return Outcome.Failure(DomainError.Forbidden())
            val kind = if (intent == DebtIntent.RecordRepayment) DebtOperationKind.REPAYMENT else DebtOperationKind.FORGIVENESS
            return data.command(
                context,
                groupId,
                debtChanges,
                setOf(201),
                ConflictType.DEBT,
                call = {
                    api.submit(
                        it,
                        groupId.wire,
                        context.key,
                        DebtOperationCreateDto(kind.name, terms.debtorUserId.wire, terms.creditorUserId.wire, terms.amount.value),
                    )
                },
            ) {
                requireNotNull(it).toDomain().also { result ->
                    val operation = result.operation
                    require(operation.groupId == groupId && operation.initiatorUserId == author && operation.kind == kind)
                    require(operation.debtorUserId == terms.debtorUserId && operation.creditorUserId == terms.creditorUserId)
                }
            }
        }

        override suspend fun decide(
            groupId: GroupId,
            target: DebtDecisionTarget,
            decision: RequestDecision,
            reason: String?,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            debtChanges,
            conflict = ConflictType.DEBT,
            call = {
                api.decide(
                    it,
                    groupId.wire,
                    target.id.value.toString(),
                    context.key,
                    DebtDecisionDto(decision.name, target.expectedVersion.value, reason),
                )
            },
        ) {
            requireNotNull(it).toDomain().also { result ->
                require(result.operation.id == target.id && result.operation.groupId == groupId && result.operation.kind == target.kind)
            }
        }

        private companion object {
            val debtChanges = setOf(ReadArea.LEDGER, ReadArea.GROUP, ReadArea.HISTORY)
        }
    }

/** Читает журнал в порядке сервера с указанными фильтрами */
internal class NetworkHistoryRepository
    @Inject
    constructor(
        private val api: HistoryApi,
        private val data: RemoteData,
    ) : HistoryRepository {
        override fun observeHistory(
            groupId: GroupId,
            filter: HistoryFilter,
            page: PageRequest,
        ) = data.observe(
            ReadQuery(ReadArea.HISTORY, "history", groupId, listOf(filter), page),
            groupAccess = true,
            asOf = Page<HistoryEvent>::asOf,
            call = {
                api.events(
                    it,
                    groupId.wire,
                    page.limit,
                    page.offset,
                    filter.lotId?.value?.toString(),
                    filter.kind?.value,
                    filter.actorUserId?.wire,
                    filter.from?.toString(),
                    filter.to?.toString(),
                )
            },
        ) { dto -> dto.toDomain(page) { it.toDomain(groupId) } }
    }

/** Читает предложения выкупа и отправляет действия их сторон */
internal class NetworkBuyoutRepository
    @Inject
    constructor(
        private val api: BuyoutsApi,
        private val data: RemoteData,
    ) : BuyoutRepository {
        override fun observeRequests(
            groupId: GroupId,
            page: PageRequest,
        ) = data.observe(
            ReadQuery(ReadArea.BUYOUT, "buyouts", groupId, page = page),
            groupAccess = true,
            asOf = Page<Buyout>::asOf,
            call = { api.buyouts(it, groupId.wire, page.limit, page.offset) },
        ) { dto -> dto.toDomain(page) { it.toDomain().also { buyout -> require(buyout.groupId == groupId) } } }

        override fun observeRequest(
            groupId: GroupId,
            id: BuyoutId,
        ) = data.observe(
            ReadQuery(ReadArea.BUYOUT, "buyout", groupId, listOf(id)),
            call = { api.buyout(it, groupId.wire, id.value.toString()) },
        ) { it.toDomain().also { buyout -> require(buyout.groupId == groupId && buyout.id == id) } }

        override suspend fun propose(
            groupId: GroupId,
            input: BuyoutProposal,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            buyoutChanges,
            setOf(201),
            ConflictType.STOCK,
            call = { api.propose(it, groupId.wire, input.lotId.value.toString(), context.key, input.toDto()) },
        ) {
            requireNotNull(it).toDomain().also { buyout ->
                require(
                    buyout.groupId == groupId && buyout.sourcePeriodId == input.sourcePeriodId && buyout.buyerUserId == context.accountId,
                )
            }
        }

        override suspend fun act(
            groupId: GroupId,
            target: BuyoutTarget,
            action: BuyoutAction,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            buyoutChanges,
            conflict = ConflictType.BUYOUT,
            call = {
                api.act(
                    it,
                    groupId.wire,
                    target.id.value.toString(),
                    context.key,
                    BuyoutActionDto(action.name, target.expectedVersion.value),
                )
            },
        ) { requireNotNull(it).toDomain().also { result -> require(result.buyout.groupId == groupId && result.buyout.id == target.id) } }

        private companion object {
            val buyoutChanges = setOf(ReadArea.BUYOUT, ReadArea.STOCK, ReadArea.LEDGER, ReadArea.GROUP, ReadArea.HISTORY)
        }
    }
