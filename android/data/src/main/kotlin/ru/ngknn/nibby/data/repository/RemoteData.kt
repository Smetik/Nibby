package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import retrofit2.Response
import ru.ngknn.nibby.data.remote.http.ConflictType
import ru.ngknn.nibby.data.remote.http.ProtectedCalls
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.data.session.SessionLease
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import java.time.Instant
import java.util.WeakHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Виды чтения, которые команды могут обновить */
internal enum class ReadArea { GROUP_LIST, GROUP, STOCK, LEDGER, BUYOUT, HISTORY }

/** Параметры снимка внутри одной сессии и API-окружения */
internal data class ReadQuery(
    val area: ReadArea,
    val projection: String,
    val groupId: GroupId? = null,
    val params: List<Any?> = emptyList(),
    val page: PageRequest? = null,
)

/** Подписки на подтвержденные ответы и инвалидация связанных запросов */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class RemoteData
    @Inject
    constructor(
        private val sessions: SessionCoordinator,
        private val remote: ProtectedCalls,
    ) {
        private val scopes = WeakHashMap<SessionLease, GroupScope>()
        private val workers = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val inFlight = mutableMapOf<ReadAttempt, SharedRead>()

        /** Загружает снимки по сети и удерживает предыдущее значение только внутри подписки */
        fun <D, T> observe(
            query: ReadQuery,
            groupAccess: Boolean = false,
            lastValue: (T) -> T = { it },
            asOf: (T) -> Instant? = { null },
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D) -> T,
        ): Flow<ReadState<T>> =
            flow<ReadState<T>> {
                val page = query.page
                if (page != null && (page.limit !in 1..100 || page.offset < 0)) {
                    emit(
                        ReadState.Unavailable(
                            DomainError.Validation.create(emptyList(), ValidationOrigin.LOCAL),
                        ),
                    )
                    return@flow
                }
                emit(ReadState.Loading)
                sessions.ready()
                sessions.leases
                    .flatMapLatest { lease ->
                        if (lease == null) {
                            flowOf(ReadState.Unavailable(sessions.inactive()))
                        } else {
                            observeLease(lease, query, groupAccess, lastValue, asOf, call, map)
                        }
                    }.buffer(0)
                    .collect { emit(it) }
            }.distinctUntilChanged()

        /** Наблюдает выбранную группу текущей сессии */
        fun activeGroup(): Flow<ActiveGroup> =
            sessions.leases
                .flatMapLatest { lease ->
                    if (lease == null) {
                        flowOf(ActiveGroup.None)
                    } else {
                        scope(lease).changes.map { changes -> changes.active?.let(ActiveGroup::Selected) ?: ActiveGroup.None }
                    }
                }.buffer(0)
                .distinctUntilChanged()

        /** Выбирает группу по свежему подтверждению сервера */
        suspend fun <D> select(
            groupId: GroupId,
            call: suspend (RequestAttempt) -> Response<D>,
            check: (D) -> Unit,
        ): Outcome<Unit> {
            sessions.ready()
            val lease = sessions.leases.value ?: return Outcome.Failure(sessions.inactive())
            val scope = scope(lease)
            val version = scope.changes.value.accessChanges[groupId]
            val result = remote.read(lease, call, check)
            if (result is Outcome.Success) {
                scope.changes.update { changes ->
                    if (changes.accessChanges[groupId] == version) {
                        changes.copy(active = groupId, lost = changes.lost - groupId)
                    } else {
                        changes
                    }
                }
                if (sessions.leases.value !== lease) return Outcome.Failure(sessions.inactive(lease))
                if (scope.changes.value.accessChanges[groupId] != version) return Outcome.Failure(DomainError.Forbidden())
            } else if (result is Outcome.Failure && result.error.confirmsGroupLoss()) {
                scope.lost(groupId, result.error)
            }
            return result
        }

        /** Выполняет защищенное чтение вне наблюдения */
        suspend fun <D, T> read(
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D) -> T,
        ): Outcome<T> {
            sessions.ready()
            val lease = sessions.leases.value ?: return Outcome.Failure(sessions.inactive())
            return remote.read(lease, call, map)
        }

        /** Передает команду серверу и обновляет затронутые подписки */
        suspend fun <D, T> command(
            context: CommandContext,
            groupId: GroupId?,
            areas: Set<ReadArea>,
            statuses: Set<Int> = setOf(200),
            conflict: ConflictType = ConflictType.OTHER,
            losesAccess: Boolean = false,
            grantsAccess: ((T) -> GroupId)? = null,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D?) -> T,
        ): Outcome<T> {
            sessions.ready()
            val lease = sessions.leases.value ?: return Outcome.Failure(sessions.inactive())
            if (lease.accountId != context.accountId) return Outcome.Failure(DomainError.AccountChanged)
            val result = remote.command(lease, context, statuses, conflict, call, map)
            if (sessions.leases.value === lease && result.invalidates()) {
                val scope = scope(lease)
                val added = (result as? Outcome.Success)?.let { grantsAccess?.invoke(it.value) }
                if (added != null) scope.granted(added)
                if (losesAccess && groupId != null && result is Outcome.Success) scope.lost(groupId)
                scope.invalidate(groupId ?: added, areas)
            }
            return result
        }

        private fun <D, T> observeLease(
            lease: SessionLease,
            query: ReadQuery,
            groupAccess: Boolean,
            lastValue: (T) -> T,
            asOf: (T) -> Instant?,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D) -> T,
        ): Flow<ReadState<T>> =
            flow {
                val scope = scope(lease)
                var previous: ReadSnapshot<T>? = null
                var accessVersion: Long? = null
                scope.changes
                    .map { changes ->
                        ReadRevision(
                            changes.revisions[query.groupId to query.area],
                            if (query.area == ReadArea.GROUP_LIST) changes.groupListAccess else changes.accessChanges[query.groupId],
                            query.groupId?.let(changes.lost::get),
                        )
                    }.distinctUntilChanged()
                    .transformLatest { revision ->
                        if (accessVersion != revision.access) previous = null
                        accessVersion = revision.access
                        if (revision.lost != null) {
                            previous = null
                            emit(ReadState.Unavailable(revision.lost))
                            return@transformLatest
                        }
                        val prior = previous
                        if (prior == null) {
                            emit(ReadState.Loading)
                        } else {
                            emit(ReadState.Data(prior, Freshness.STALE, StaleReason.INVALIDATED))
                        }
                        val attempt = ReadAttempt(lease, query, revision)
                        val result =
                            share(attempt) {
                                remote.read(lease, call) {
                                    val value = map(it)
                                    ReadSnapshot(value, Instant.now(), asOf(value))
                                }
                            }
                        when (result) {
                            is Outcome.Success -> {
                                val value = result.value
                                previous = value.copy(value = lastValue(value.value))
                                emit(ReadState.Data(value, Freshness.CURRENT))
                            }

                            is Outcome.Failure -> {
                                if (groupAccess && query.groupId != null &&
                                    result.error.confirmsGroupLoss()
                                ) {
                                    scope.lost(query.groupId, result.error)
                                }
                                val retained = if (result.error.closesSnapshot()) null else prior
                                previous = retained
                                emit(readFailure(result.error, retained))
                            }

                            is Outcome.Indeterminate -> {
                                emit(readFailure(result.cause, prior))
                            }
                        }
                    }.buffer(0)
                    .collect { emit(it) }
            }

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T> share(
            attempt: ReadAttempt,
            load: suspend () -> Outcome<ReadSnapshot<T>>,
        ): Outcome<ReadSnapshot<T>> {
            val work =
                synchronized(inFlight) {
                    val job =
                        inFlight.getOrPut(attempt) {
                            SharedRead(workers.async(start = CoroutineStart.LAZY) { load() })
                        }
                    ++job.observers
                    job
                }
            return try {
                work.result.await() as Outcome<ReadSnapshot<T>>
            } finally {
                synchronized(inFlight) {
                    if (--work.observers == 0) {
                        inFlight.remove(attempt)
                        work.result.cancel()
                    }
                }
            }
        }

        @Synchronized
        private fun scope(lease: SessionLease): GroupScope = scopes.getOrPut(lease, ::GroupScope)

        private class SharedRead(
            val result: Deferred<Outcome<ReadSnapshot<*>>>,
            var observers: Int = 0,
        )

        private data class ReadAttempt(
            val lease: SessionLease,
            val query: ReadQuery,
            val revision: ReadRevision,
        )

        private data class ReadRevision(
            val number: Long?,
            val access: Long?,
            val lost: DomainError?,
        )
    }

private class GroupScope {
    val changes = MutableStateFlow(GroupChanges())

    fun invalidate(
        groupId: GroupId?,
        areas: Set<ReadArea>,
    ) {
        changes.update { state ->
            val versions = state.revisions.toMutableMap()
            areas.forEach { area ->
                val key = (if (area == ReadArea.GROUP_LIST) null else groupId) to area
                versions[key] = (versions[key] ?: 0) + 1
            }
            state.copy(revisions = versions)
        }
    }

    fun lost(
        groupId: GroupId,
        error: DomainError = DomainError.Forbidden(),
    ) {
        changes.update {
            if (groupId in it.lost) {
                it
            } else {
                it.copy(
                    active = it.active?.takeUnless { selected -> selected == groupId },
                    lost = it.lost + (groupId to error),
                    accessChanges = it.accessChanges + (groupId to ((it.accessChanges[groupId] ?: 0) + 1)),
                    groupListAccess = it.groupListAccess + 1,
                )
            }
        }
    }

    fun granted(groupId: GroupId) {
        changes.update {
            it.copy(lost = it.lost - groupId, accessChanges = it.accessChanges + (groupId to ((it.accessChanges[groupId] ?: 0) + 1)))
        }
    }
}

private data class GroupChanges(
    val active: GroupId? = null,
    val lost: Map<GroupId, DomainError> = emptyMap(),
    val groupListAccess: Long = 0,
    val revisions: Map<Pair<GroupId?, ReadArea>, Long> = emptyMap(),
    val accessChanges: Map<GroupId, Long> = emptyMap(),
)

private fun Outcome<*>.invalidates(): Boolean =
    when (this) {
        is Outcome.Success, is Outcome.Indeterminate -> {
            true
        }

        is Outcome.Failure -> {
            error is DomainError.VersionConflict || error is DomainError.PeriodChanged ||
                error is DomainError.InsufficientStock || error is DomainError.DebtChanged || error is DomainError.StaleRequest
        }
    }

private fun DomainError.confirmsGroupLoss(): Boolean =
    (this is DomainError.Forbidden || this is DomainError.NotFound) && remote?.code in setOf("FORBIDDEN", "NOT_FOUND")

private fun DomainError.closesSnapshot(): Boolean =
    this is DomainError.Forbidden || this is DomainError.NotFound || this is DomainError.SessionRequired ||
        this is DomainError.SessionExpired || this == DomainError.AccountChanged

private fun <T> readFailure(
    error: DomainError,
    previous: ReadSnapshot<T>?,
): ReadState<T> =
    if (previous == null) {
        ReadState.Unavailable(error)
    } else {
        val reason = if (error == DomainError.Offline) StaleReason.OFFLINE else StaleReason.REFRESH_FAILED
        ReadState.Data(previous, Freshness.STALE, reason, error)
    }
