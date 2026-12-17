package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import retrofit2.Response
import ru.ngknn.nibby.data.local.LocalSessionData
import ru.ngknn.nibby.data.local.db.CacheKey
import ru.ngknn.nibby.data.local.mapper.SnapshotCodec
import ru.ngknn.nibby.data.local.model.ACCOUNT_SCOPE
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedAccess
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.local.model.SnapshotItem
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.ConflictType
import ru.ngknn.nibby.data.remote.http.NetworkAvailability
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.ProtectedCalls
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.data.session.SessionLease
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.Group
import java.time.DateTimeException
import java.time.Instant
import java.util.WeakHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Виды чтения, которые команды могут обновить */
internal enum class ReadArea { GROUP_LIST, GROUP, STOCK, LEDGER, BUYOUT, HISTORY }

/** Параметры, совпадающие с фактическим запросом Retrofit */
internal data class ReadQuery(
    val area: ReadArea,
    val projection: String,
    val groupId: GroupId? = null,
    val params: List<String?> = emptyList(),
    val page: PageRequest? = null,
) {
    /** Собирает ключ снимка без потери null, пустой строки и размера страницы */
    fun key(account: CacheAccount): CacheKey =
        CacheKey(
            account.environmentId,
            account.accountId,
            groupId?.wire ?: ACCOUNT_SCOPE,
            "${area.name}/$projection",
            JsonArray(
                listOf(page?.limit?.let(::JsonPrimitive) ?: JsonNull) + params.map { it?.let(::JsonPrimitive) ?: JsonNull },
            ).toString(),
            page?.offset ?: -1,
        )
}

/** Читает подтвержденные снимки и согласует обновления с областью текущей сессии */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class RemoteData
    @Inject
    constructor(
        private val sessions: SessionCoordinator,
        private val remote: ProtectedCalls,
        private val groups: GroupsApi,
        private val network: NetworkStatus,
        private val local: LocalSessionData,
    ) {
        private val scopes = WeakHashMap<SessionLease, CacheReadScope>()
        private val workers = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val inFlight = mutableMapOf<ReadAttempt, SharedRead>()

        /** Наблюдает карточку или чтение без пагинации */
        fun <D, T> observe(
            query: ReadQuery,
            cache: SnapshotCodec<D>? = null,
            asOf: (T) -> Instant? = { null },
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D) -> T,
        ): Flow<ReadState<T>> = observe(ReadSpec(query, cache, asOf, { attempt, _ -> call(attempt) }, { dto, _ -> map(dto) }))

        /** Наблюдает страницу и использует тот же фильтр при возврате к первому смещению */
        fun <D, T> observePage(
            query: ReadQuery,
            cache: SnapshotCodec<D>,
            asOf: (Page<T>) -> Instant?,
            call: suspend (RequestAttempt, PageRequest) -> Response<D>,
            map: (D, PageRequest) -> Page<T>,
        ): Flow<ReadState<Page<T>>> = observeDetailedPage(query, cache, asOf, call, Page<T>::without, map)

        /** Сохраняет список одним снимком после успешного чтения всех страниц */
        fun <D, T, I> observeCompletePage(
            query: ReadQuery,
            cache: SnapshotCodec<PageDto<D>>,
            call: suspend (RequestAttempt, PageRequest) -> Response<PageDto<D>>,
            id: (T) -> I,
            map: (D) -> T,
        ): Flow<ReadState<Page<T>>> =
            observe(
                ReadSpec(
                    query = query,
                    cache = cache,
                    asOf = Page<T>::asOf,
                    call = { attempt, _ -> readCompletePage(attempt, call, id, map) },
                    map = { dto, _ ->
                        require(dto.nextOffset == null)
                        Page.create(dto.items.map(map), null, Instant.parse(dto.asOf))
                    },
                    omit = Page<T>::without,
                ),
            )

        /** Наблюдает страницу со своим заголовком и атомарно обновляет оба значения */
        fun <D, T> observeDetailedPage(
            query: ReadQuery,
            cache: SnapshotCodec<D>,
            asOf: (T) -> Instant?,
            call: suspend (RequestAttempt, PageRequest) -> Response<D>,
            omit: (T, Set<Int>) -> T,
            map: (D, PageRequest) -> T,
        ): Flow<ReadState<T>> =
            observe(
                ReadSpec(
                    query,
                    cache,
                    asOf,
                    { attempt, page -> call(attempt, requireNotNull(page)) },
                    { dto, page -> map(dto, requireNotNull(page)) },
                    omit,
                ),
            )

        /** Наблюдает сохраненный выбор в пределах подтвержденной области */
        fun activeGroup(): Flow<ActiveGroup> =
            flow {
                sessions.ready()
                sessions.leases
                    .flatMapLatest { lease ->
                        if (lease == null) {
                            flowOf(ActiveGroup.None)
                        } else {
                            val account = sessions.cacheAccount(lease)
                            combine(
                                local.activeGroup.observe(account),
                                local.snapshots.available(account),
                                scope(lease).changes,
                            ) { group, available, changes ->
                                if (group != null && group.wire in available && group !in changes.blocked && group !in changes.lost &&
                                    sessions.leases.value === lease
                                ) {
                                    ActiveGroup.Selected(group)
                                } else {
                                    ActiveGroup.None
                                }
                            }.catchLocal { emit(ActiveGroup.None) }
                        }
                    }.buffer(0)
                    .distinctUntilChanged()
                    .collect { emit(it) }
            }

        /** Выбирает группу при подтвержденном членстве */
        suspend fun select(groupId: GroupId): Outcome<Unit> {
            sessions.ready()
            val lease = sessions.leases.value ?: return Outcome.Failure(sessions.inactive())
            val scope = scope(lease)
            val account = sessions.cacheAccount(lease)
            val version = scope.changes.value.access[groupId]
            if (scope.changes.value.checkingAccess(groupId)) return Outcome.Failure(DomainError.Forbidden())
            if (!network.isConnected()) {
                return scope.lock.withLock {
                    val changes = scope.changes.value
                    if (groupId in changes.blocked || groupId in changes.lost) return@withLock Outcome.Failure(DomainError.Forbidden())
                    val saved =
                        localAccess(lease) {
                            if (local.snapshots.access(account, groupId.wire) != CachedAccess.AVAILABLE) {
                                false
                            } else {
                                local.activeGroup.select(account, groupId)
                                true
                            }
                        }
                    if (saved ==
                        true
                    ) {
                        Outcome.Success(Unit)
                    } else {
                        Outcome.Failure(if (saved == null) DomainError.LocalStorage else DomainError.Offline)
                    }
                }
            }
            val confirmed = groups.getGroup(lease, groupId)
            return scope.lock.withLock {
                if (sessions.leases.value !== lease) return@withLock Outcome.Failure(sessions.inactive(lease))
                val changes = scope.changes.value
                if (version != changes.access[groupId] || changes.checkingAccess(groupId)) {
                    return@withLock Outcome.Failure(DomainError.Forbidden())
                }
                when (confirmed) {
                    is Outcome.Success -> {
                        val saved =
                            localAccess(lease) {
                                local.snapshots.markAccess(account, groupId.wire, CachedAccess.AVAILABLE)
                                local.activeGroup.select(account, groupId)
                            }
                        if (saved == null) return@withLock Outcome.Failure(DomainError.LocalStorage)
                        scope.allow(groupId)
                        Outcome.Success(Unit)
                    }

                    is Outcome.Failure -> {
                        if (confirmed.error.isMissingGroup()) forgetGroup(lease, scope, groupId, confirmed.error)
                        confirmed
                    }

                    is Outcome.Indeterminate -> {
                        confirmed
                    }
                }
            }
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

        /** Фиксирует инвалидацию перед отправкой и обновляет подписки после завершения */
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
            if (!network.isConnected()) return Outcome.Failure(DomainError.Offline)
            val scope = scope(lease)
            val account = sessions.cacheAccount(lease)
            val changed = areas.mapNotNull { area -> area.affected(groupId) }.toSet()
            val accessGroup = groupId?.takeIf { losesAccess }
            var previousAccess: CachedAccess? = null
            var opened = false
            var result: Outcome<T>? = null
            try {
                val prepared =
                    scope.lock.withLock {
                        localAccess(lease) {
                            if (accessGroup != null) {
                                previousAccess = local.snapshots.access(account, accessGroup.wire)
                                local.snapshots.markAccess(account, accessGroup.wire, CachedAccess.VERIFY_REQUIRED)
                                scope.block(accessGroup)
                            }
                            scope.start(changed)
                            opened = true
                            invalidate(account, changed)
                            true
                        }
                    }
                if (prepared != true) return Outcome.Failure(DomainError.LocalStorage).also { result = it }
                return remote.command(lease, context, statuses, conflict, call, map).also { result = it }
            } finally {
                if (opened) {
                    withContext(NonCancellable) {
                        scope.lock.withLock {
                            try {
                                if (sessions.leases.value === lease) {
                                    val completed = result
                                    if (completed is Outcome.Success) {
                                        val added = grantsAccess?.invoke(completed.value)
                                        if (added != null) {
                                            localAccess(lease) {
                                                local.snapshots.markAccess(account, added.wire, CachedAccess.AVAILABLE)
                                                invalidate(account, areas.mapNotNull { it.affected(added) }.toSet())
                                            }
                                            scope.allow(added)
                                            scope.bump(areas.mapNotNull { it.affected(added) }.toSet() - changed)
                                        }
                                        if (accessGroup != null) forgetGroup(lease, scope, accessGroup, DomainError.NotFound())
                                    } else if (completed is Outcome.Failure && accessGroup != null &&
                                        previousAccess == CachedAccess.AVAILABLE &&
                                        scope.changes.value.pending[ReadArea.GROUP.affected(accessGroup)] == 1
                                    ) {
                                        val permitted =
                                            localAccess(lease) {
                                                local.snapshots.markAccess(account, accessGroup.wire, CachedAccess.AVAILABLE)
                                            }
                                        if (permitted != null) scope.allow(accessGroup)
                                    }
                                }
                            } finally {
                                scope.finish(changed)
                            }
                        }
                        if (accessGroup != null && result !is Outcome.Success &&
                            scope.changes.value.blocked
                                .contains(accessGroup)
                        ) {
                            workers.launch { verifyGroup(lease, scope, accessGroup) }
                        }
                    }
                }
            }
        }

        private fun <D, T> observe(spec: ReadSpec<D, T>): Flow<ReadState<T>> =
            flow<ReadState<T>> {
                val page = spec.query.page
                if (page != null && (page.limit !in 1..100 || page.offset < 0)) {
                    emit(ReadState.Unavailable(DomainError.Validation.create(emptyList(), ValidationOrigin.LOCAL)))
                    return@flow
                }
                emit(ReadState.Loading)
                sessions.ready()
                sessions.leases
                    .flatMapLatest { lease ->
                        if (lease == null) flowOf(ReadState.Unavailable(sessions.inactive())) else observeLease(lease, spec)
                    }.buffer(0)
                    .collect { emit(it) }
            }.distinctUntilChanged()

        private fun <D, T> observeLease(
            lease: SessionLease,
            spec: ReadSpec<D, T>,
        ): Flow<ReadState<T>> {
            val scope = scope(lease)
            val account = sessions.cacheAccount(lease)
            val query = spec.query
            val groupId = query.groupId
            val key = query.key(account)
            return flow<ReadState<T>> {
                var missing: Pair<Long?, NetworkAvailability>? = null
                combine(scope.changes.map { it.revision(query, key) }.distinctUntilChanged(), network.observe()) { revision, connectivity ->
                    revision to connectivity
                }.transformLatest { (revision, connectivity) ->
                    if (sessions.leases.value !== lease) return@transformLatest
                    val stopped = revision.lost
                    if (stopped != null) {
                        emit(ReadState.Unavailable(stopped))
                        return@transformLatest
                    }
                    val access = groupId?.let { localAccess(lease) { local.snapshots.access(account, it.wire) } }
                    val blocked = revision.blocked || access == CachedAccess.VERIFY_REQUIRED
                    val cached = if (blocked || spec.cache == null) LocalRead(null) else readCache(lease, spec, key)
                    val snapshot = cached.snapshot
                    val offline = connectivity == NetworkAvailability.OFFLINE
                    if (offline) {
                        emit(readFailure(if (blocked) DomainError.Forbidden() else cached.error ?: DomainError.Offline, snapshot))
                        return@transformLatest
                    }
                    if (snapshot != null) {
                        val reason = if (revision.pending || cached.invalidated) StaleReason.INVALIDATED else StaleReason.CHECKING
                        emit(ReadState.Data(snapshot, Freshness.STALE, reason, cached.error))
                    } else if (blocked) {
                        emit(ReadState.Unavailable(DomainError.Forbidden()))
                    } else {
                        emit(ReadState.Loading)
                    }
                    if (revision.pending) return@transformLatest

                    if (groupId != null && blocked) {
                        val error = verifyGroup(lease, scope, groupId)
                        if (error != null) emit(ReadState.Unavailable(error))
                        if (scope.changes.value.revision(query, key) != revision || error != null) return@transformLatest
                    }

                    if (missing == (revision.number to connectivity)) {
                        emit(ReadState.Unavailable(DomainError.NotFound()))
                        return@transformLatest
                    }

                    val expected = if (key.offset > 0) localAccess(lease) { local.snapshots.expectsPage(key) } else true
                    if (expected == false && spec.cache != null) {
                        val first = spec.firstPage()
                        val base = readCache(lease, first, first.query.key(account))
                        if (base.snapshot == null || base.invalidated) {
                            val seeded = refresh(lease, scope, first, scope.changes.value.revision(first.query, first.query.key(account)))
                            if (seeded is Outcome.Failure) {
                                emit(readFailure(seeded.error, snapshot))
                                return@transformLatest
                            }
                        }
                        if (scope.changes.value.revision(query, key) == revision) emit(readFailure(DomainError.NotFound(), snapshot))
                        return@transformLatest
                    }

                    val result = refresh(lease, scope, spec, revision)
                    if (scope.changes.value.revision(query, key) != revision || sessions.leases.value !== lease) return@transformLatest
                    when (result) {
                        is Outcome.Success -> {
                            val fresh = result.value
                            emit(ReadState.Data(fresh.snapshot, Freshness.CURRENT, refreshError = fresh.storageError))
                            if (spec.cache != null && fresh.snapshot.isPersisted) {
                                followRoom(lease, scope, spec, key, fresh.snapshot.fetchedAt).collect { emit(it) }
                            } else {
                                delay(remainingFreshness(fresh.receivedAt))
                                // Приглашение можно выдать только из подтвержденного сетевого ответа
                                if (query.projection == "group") {
                                    emit(ReadState.Unavailable(DomainError.LocalStorage))
                                } else {
                                    emit(ReadState.Data(fresh.snapshot, Freshness.STALE, StaleReason.EXPIRED))
                                }
                            }
                        }

                        is Outcome.Failure -> {
                            val error = result.error
                            if (groupId != null && error.isMissingGroup()) {
                                if (query.projection == "group") {
                                    scope.lock.withLock {
                                        if (scope.changes.value.revision(query, key) == revision) forgetGroup(lease, scope, groupId, error)
                                    }
                                } else {
                                    missing = revision.number to connectivity
                                    handleMissingResource(lease, scope, groupId, query, revision)
                                }
                            }
                            val prior = if (error.closesSnapshot()) null else snapshot
                            emit(readFailure(error, prior))
                            if (spec.cache != null && !error.closesSnapshot()) {
                                followRoom(lease, scope, spec, key, prior?.fetchedAt).collect { emit(it) }
                            }
                        }

                        is Outcome.Indeterminate -> {
                            emit(readFailure(result.cause, snapshot))
                        }
                    }
                }.buffer(0)
                    .collect { emit(it) }
            }
        }

        private suspend fun <D, T> refresh(
            lease: SessionLease,
            scope: CacheReadScope,
            spec: ReadSpec<D, T>,
            revision: ReadRevision,
        ): Outcome<FreshSnapshot<T>> =
            share(ReadAttempt(lease, spec.query, revision)) {
                val query = spec.query
                val result =
                    remote.read(lease, { spec.call(it, query.page) }) { dto ->
                        val value = spec.map(dto, query.page)
                        val content = spec.cache?.pack(dto)
                        require(
                            content == null || content.items
                                .map { it.id }
                                .toSet()
                                .size == content.items.size,
                        )
                        ConfirmedRead(ReadSnapshot(value, Instant.now(), spec.asOf(value)), content)
                    }
                when (result) {
                    is Outcome.Success -> {
                        val receivedAt = System.nanoTime()
                        val reading = result.value
                        val content = reading.content
                        if (content == null) return@share Outcome.Success(FreshSnapshot(reading.snapshot, receivedAt))
                        val account = sessions.cacheAccount(lease)
                        val key = query.key(account)
                        val saved =
                            scope.lock.withLock {
                                if (scope.changes.value.revision(query, key) != revision || sessions.leases.value !== lease) {
                                    return@withLock SavedRead(reading.snapshot.value, false)
                                }
                                localAccess(lease) {
                                    val snapshot = CachedSnapshot(key, content, reading.snapshot.fetchedAt, reading.snapshot.serverAsOf)
                                    val grants = if (spec.cache?.confirmsGroups == true) content.items.map { it.id } else emptyList()
                                    if (local.snapshots.save(snapshot, grants)) {
                                        val hidden = hiddenItems(scope, query, account)
                                        val omitted = content.items.omitted(local.snapshots.priorItems(key) + hidden)
                                        scope.accepted(key, snapshot.fetchedAt, receivedAt)
                                        if (key.offset >= 0) scope.advancePages(key)
                                        SavedRead(spec.omit(reading.snapshot.value, omitted), true)
                                    } else {
                                        SavedRead(reading.snapshot.value, false)
                                    }
                                }
                            }
                        if (saved?.stored == false) {
                            Outcome.Failure(DomainError.NotFound())
                        } else {
                            val value =
                                saved?.value ?: run {
                                    val hidden = localAccess(lease) { hiddenItems(scope, query, account) } ?: hiddenItems(scope, query)
                                    spec.omit(reading.snapshot.value, content.items.omitted(hidden))
                                }
                            val snapshot = reading.snapshot.copy(value = value, isPersisted = saved != null)
                            if (saved != null && spec.cache?.confirmsGroups == true) {
                                workers.launch { verifySelectedGroup(lease, scope, content.items.map { it.id }.toSet()) }
                            }
                            Outcome.Success(FreshSnapshot(snapshot, receivedAt, if (saved == null) DomainError.LocalStorage else null))
                        }
                    }

                    is Outcome.Failure -> {
                        result
                    }

                    is Outcome.Indeterminate -> {
                        result
                    }
                }
            }

        private suspend fun <D, T> readCache(
            lease: SessionLease,
            spec: ReadSpec<D, T>,
            key: CacheKey,
        ): LocalRead<T> {
            val codec = spec.cache ?: return LocalRead(null)
            val record =
                try {
                    local.access(sessions.cacheAccount(lease), { sessions.leases.value === lease }) { local.snapshots.observe(key).first() }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    if (error is DateTimeException || error is IllegalArgumentException) localAccess(lease) { local.snapshots.drop(key) }
                    return LocalRead(null, error = DomainError.LocalStorage)
                } ?: return LocalRead(null)
            return decodeRecord(lease, spec, key, codec, record)
        }

        private fun <D, T> followRoom(
            lease: SessionLease,
            scope: CacheReadScope,
            spec: ReadSpec<D, T>,
            key: CacheKey,
            displayedAt: Instant?,
        ): Flow<ReadState<T>> =
            local.snapshots
                .observe(key)
                .transformLatest { record ->
                    if (record == null || sessions.leases.value !== lease) return@transformLatest
                    val acceptedAt = scope.lock.withLock { scope.receivedAt(key, record.fetchedAt) }
                    val localRead = decodeRecord(lease, spec, key, requireNotNull(spec.cache), record)
                    val snapshot = localRead.snapshot
                    if (snapshot == null) {
                        emit(ReadState.Unavailable(localRead.error ?: DomainError.LocalStorage))
                        return@transformLatest
                    }
                    if (acceptedAt != null && !localRead.invalidated) {
                        if (displayedAt != snapshot.fetchedAt) emit(ReadState.Data(snapshot, Freshness.CURRENT))
                        delay(remainingFreshness(acceptedAt))
                        emit(ReadState.Data(snapshot, Freshness.STALE, StaleReason.EXPIRED))
                    } else if (displayedAt != snapshot.fetchedAt || localRead.invalidated) {
                        val reason = if (localRead.invalidated) StaleReason.INVALIDATED else StaleReason.CHECKING
                        emit(ReadState.Data(snapshot, Freshness.STALE, reason))
                    }
                }.catchLocal { emit(ReadState.Unavailable(DomainError.LocalStorage)) }

        private suspend fun <D, T> decodeRecord(
            lease: SessionLease,
            spec: ReadSpec<D, T>,
            key: CacheKey,
            codec: SnapshotCodec<D>,
            record: CachedSnapshot,
        ): LocalRead<T> {
            val query = spec.query
            val hidden =
                if (query.area == ReadArea.GROUP_LIST) {
                    val account = sessions.cacheAccount(lease)
                    localAccess(lease) { hiddenItems(scope(lease), query, account) }
                        ?: return LocalRead(null, error = DomainError.LocalStorage)
                } else {
                    emptySet()
                }
            return try {
                val value = spec.map(codec.unpack(record), spec.query.page)
                val prefix = if (key.offset > 0) localAccess(lease) { local.snapshots.priorItems(key) }.orEmpty() else emptySet()
                val omitted = record.content.items.omitted(prefix + hidden)
                LocalRead(
                    ReadSnapshot(spec.omit(value, omitted), record.fetchedAt, record.serverAsOf, isPersisted = true),
                    record.invalidatedAt != null,
                )
            } catch (_: IllegalArgumentException) {
                localAccess(lease) { local.snapshots.drop(key) }
                LocalRead(null, error = DomainError.Protocol())
            } catch (_: DateTimeException) {
                localAccess(lease) { local.snapshots.drop(key) }
                LocalRead(null, error = DomainError.Protocol())
            }
        }

        private fun remainingFreshness(receivedAt: Long): Long =
            (FRESH_MILLIS - (System.nanoTime() - receivedAt) / 1_000_000).coerceAtLeast(0)

        private suspend fun handleMissingResource(
            lease: SessionLease,
            scope: CacheReadScope,
            groupId: GroupId,
            query: ReadQuery,
            revision: ReadRevision,
        ) {
            withContext(NonCancellable) {
                scope.lock.withLock {
                    val account = sessions.cacheAccount(lease)
                    if (scope.changes.value.revision(query, query.key(account)) != revision ||
                        sessions.leases.value !== lease
                    ) {
                        return@withLock
                    }
                    localAccess(lease) {
                        local.snapshots.markAccess(account, groupId.wire, CachedAccess.VERIFY_REQUIRED)
                        local.snapshots.drop(query.key(account))
                    }
                    scope.block(groupId)
                }
            }
            workers.launch { verifyGroup(lease, scope, groupId) }
        }

        private suspend fun verifySelectedGroup(
            lease: SessionLease,
            scope: CacheReadScope,
            listed: Set<String>,
        ) {
            val account = sessions.cacheAccount(lease)
            val group = localAccess(lease) { local.activeGroup.observe(account).first() } ?: return
            if (group.wire in listed) return
            scope.verifier(group).withLock {
                val changes = scope.changes.value
                if (group in changes.lost || changes.checkingAccess(group)) return@withLock
                val check = groups.getGroup(lease, group)
                if (check is Outcome.Failure && check.error.isMissingGroup()) {
                    scope.lock.withLock {
                        if (changes.access[group] == scope.changes.value.access[group] && sessions.leases.value === lease) {
                            forgetGroup(lease, scope, group, check.error)
                        }
                    }
                }
            }
        }

        private suspend fun verifyGroup(
            lease: SessionLease,
            scope: CacheReadScope,
            groupId: GroupId,
        ): DomainError? =
            scope.verifier(groupId).withLock {
                val account = sessions.cacheAccount(lease)
                val changes = scope.changes.value
                if (changes.lost[groupId] != null) return@withLock changes.lost[groupId]
                if (changes.checkingAccess(groupId)) return@withLock DomainError.Forbidden()
                if (groupId !in changes.blocked &&
                    localAccess(lease) { local.snapshots.access(account, groupId.wire) } != CachedAccess.VERIFY_REQUIRED
                ) {
                    return@withLock null
                }
                val checked = groups.getGroup(lease, groupId)
                scope.lock.withLock check@{
                    if (changes.access[groupId] != scope.changes.value.access[groupId] || sessions.leases.value !== lease) {
                        return@check DomainError.Forbidden()
                    }
                    when (checked) {
                        is Outcome.Success -> {
                            if (localAccess(lease) { local.snapshots.markAccess(account, groupId.wire, CachedAccess.AVAILABLE) } == null) {
                                DomainError.LocalStorage
                            } else {
                                scope.allow(groupId)
                                null
                            }
                        }

                        is Outcome.Failure -> {
                            if (checked.error.isMissingGroup()) forgetGroup(lease, scope, groupId, checked.error)
                            checked.error
                        }

                        is Outcome.Indeterminate -> {
                            checked.cause
                        }
                    }
                }
            }

        private suspend fun forgetGroup(
            lease: SessionLease,
            scope: CacheReadScope,
            id: GroupId,
            error: DomainError,
        ) {
            val account = sessions.cacheAccount(lease)
            val removed = localAccess(lease) { local.snapshots.removeGroup(account, id.wire) }
            if (removed == null) localAccess(lease) { local.snapshots.markAccess(account, id.wire, CachedAccess.VERIFY_REQUIRED) }
            localAccess(lease) { local.activeGroup.clearGroup(account, id) }
            scope.lose(id, error)
        }

        private suspend fun GroupsApi.getGroup(
            lease: SessionLease,
            id: GroupId,
        ): Outcome<Group> = remote.read(lease, { group(it, id.wire) }) { it.toDomain().group.also { group -> require(group.id == id) } }

        private suspend fun hiddenItems(
            scope: CacheReadScope,
            query: ReadQuery,
            account: CacheAccount? = null,
        ): Set<String> =
            if (query.area == ReadArea.GROUP_LIST) {
                val state = scope.changes.value
                val stored = account?.let { local.snapshots.awaitingVerification(it) }.orEmpty()
                stored + (state.blocked + state.lost.keys).map(GroupId::wire)
            } else {
                emptySet()
            }

        private suspend fun invalidate(
            account: CacheAccount,
            keys: Set<AffectedArea>,
        ) {
            val areas = keys.groupBy({ it.group?.wire ?: ACCOUNT_SCOPE }, { it.area.name }).mapValues { it.value.toSet() }
            local.snapshots.invalidate(account, areas)
        }

        private suspend fun <T> localAccess(
            lease: SessionLease,
            action: suspend () -> T,
        ): T? =
            try {
                local.access(sessions.cacheAccount(lease), { sessions.leases.value === lease }, action)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                null
            }

        @Suppress("UNCHECKED_CAST")
        private suspend fun <T> share(
            attempt: ReadAttempt,
            load: suspend () -> Outcome<FreshSnapshot<T>>,
        ): Outcome<FreshSnapshot<T>> {
            val work =
                synchronized(inFlight) {
                    inFlight
                        .getOrPut(attempt) {
                            SharedRead(workers.async(start = CoroutineStart.LAZY) { load() })
                        }.also { ++it.observers }
                }
            return try {
                work.result.await() as Outcome<FreshSnapshot<T>>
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
        private fun scope(lease: SessionLease): CacheReadScope = scopes.getOrPut(lease, ::CacheReadScope)

        private companion object {
            const val FRESH_MILLIS = 5 * 60 * 1000L
        }
    }

private fun ReadScopeState.checkingAccess(groupId: GroupId): Boolean =
    groupId in blocked && (pending[ReadArea.GROUP.affected(groupId)] ?: 0) > 0

private data class SavedRead<T>(
    val value: T,
    val stored: Boolean,
)

/** Собирает страницы в серверном порядке и возвращает первый отказ целиком */
internal suspend fun <D, T, I> readCompletePage(
    attempt: RequestAttempt,
    call: suspend (RequestAttempt, PageRequest) -> Response<PageDto<D>>,
    id: (T) -> I,
    map: (D) -> T,
): Response<PageDto<D>> {
    val items = linkedMapOf<I, D>()
    var asOf: Instant? = null
    var offset = 0
    while (true) {
        val request = PageRequest(limit = 100, offset = offset)
        val response = call(attempt, request)
        if (response.code() != 200) return response
        val dto = requireNotNull(response.body())
        val page = dto.toDomain(request, map)
        asOf = minOf(asOf ?: page.asOf, page.asOf)
        page.items.forEachIndexed { index, item -> items.putIfAbsent(id(item), dto.items[index]) }
        offset = page.nextOffset ?: return Response.success(PageDto(items.values.toList(), null, asOf.toString()))
    }
}

private fun List<SnapshotItem>.omitted(ids: Set<String>): Set<Int> =
    if (ids.isEmpty()) emptySet() else indices.filter { this[it].id in ids }.toSet()

/** Сохраняет смещение сервера при исключении уже показанных строк */
internal fun <T> Page<T>.without(indices: Set<Int>): Page<T> =
    if (indices.isEmpty()) this else Page.create(items.filterIndexed { index, _ -> index !in indices }, nextOffset, asOf)
