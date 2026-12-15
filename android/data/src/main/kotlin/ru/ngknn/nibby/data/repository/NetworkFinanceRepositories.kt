package ru.ngknn.nibby.data.repository

import ru.ngknn.nibby.data.local.mapper.SnapshotCodecs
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
        ) = data.observePage(
            ReadQuery(ReadArea.LEDGER, "debts", groupId, page = page),
            cache = SnapshotCodecs.debts,
            asOf = Page<DebtPair>::asOf,
            call = { attempt, requested -> api.debts(attempt, groupId.wire, requested.limit, requested.offset) },
        ) { dto, requested -> dto.toDomain(requested) { it.toDomain() } }

        override fun observeDebtDetails(
            groupId: GroupId,
            other: UserId,
            page: PageRequest,
        ) = data.observeDetailedPage(
            ReadQuery(ReadArea.LEDGER, "debt", groupId, listOf(other.wire), page),
            cache = SnapshotCodecs.debtDetails,
            asOf = { it.charges.asOf },
            call = { attempt, requested -> api.debt(attempt, groupId.wire, other.wire, requested.limit, requested.offset) },
            omit = { details, indices -> details.copy(charges = details.charges.without(indices)) },
        ) { dto, requested ->
            dto.toDomain(requested).also { require(other == it.balance.firstUserId || other == it.balance.secondUserId) }
        }

        override fun observeRequests(
            groupId: GroupId,
            filter: DebtRequestFilter,
            page: PageRequest,
        ) = data.observePage(
            ReadQuery(
                ReadArea.LEDGER,
                "debtOperations",
                groupId,
                listOf(filter.otherUserId?.wire, filter.kind?.name, filter.state?.name),
                page,
            ),
            cache = SnapshotCodecs.debtRequests,
            asOf = Page<DebtOperation>::asOf,
            call = { attempt, requested ->
                api.operations(
                    attempt,
                    groupId.wire,
                    requested.limit,
                    requested.offset,
                    filter.otherUserId?.wire,
                    filter.kind?.name,
                    filter.state?.name,
                )
            },
        ) { dto, requested -> dto.toDomain(requested) { it.toDomain().also { operation -> require(operation.groupId == groupId) } } }

        override fun observeRequest(
            groupId: GroupId,
            id: DebtOperationId,
        ) = data.observe(
            ReadQuery(ReadArea.LEDGER, "debtOperation", groupId, listOf(id.value.toString())),
            cache = SnapshotCodecs.debtRequest,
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
        ) = data.observePage(
            ReadQuery(
                ReadArea.HISTORY,
                "history",
                groupId,
                listOf(
                    filter.lotId?.value?.toString(),
                    filter.kind?.value,
                    filter.actorUserId?.wire,
                    filter.from?.toString(),
                    filter.to?.toString(),
                ),
                page,
            ),
            cache = SnapshotCodecs.history,
            asOf = Page<HistoryEvent>::asOf,
            call = { attempt, requested ->
                api.events(
                    attempt,
                    groupId.wire,
                    requested.limit,
                    requested.offset,
                    filter.lotId?.value?.toString(),
                    filter.kind?.value,
                    filter.actorUserId?.wire,
                    filter.from?.toString(),
                    filter.to?.toString(),
                )
            },
        ) { dto, requested -> dto.toDomain(requested) { it.toDomain(groupId) } }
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
        ) = data.observePage(
            ReadQuery(ReadArea.BUYOUT, "buyouts", groupId, page = page),
            cache = SnapshotCodecs.buyouts,
            asOf = Page<Buyout>::asOf,
            call = { attempt, requested -> api.buyouts(attempt, groupId.wire, requested.limit, requested.offset) },
        ) { dto, requested -> dto.toDomain(requested) { it.toDomain().also { buyout -> require(buyout.groupId == groupId) } } }

        override fun observeRequest(
            groupId: GroupId,
            id: BuyoutId,
        ) = data.observe(
            ReadQuery(ReadArea.BUYOUT, "buyout", groupId, listOf(id.value.toString())),
            cache = SnapshotCodecs.buyout,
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
