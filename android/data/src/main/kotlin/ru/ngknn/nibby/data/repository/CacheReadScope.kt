package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import retrofit2.Response
import ru.ngknn.nibby.data.local.db.CacheKey
import ru.ngknn.nibby.data.local.mapper.SnapshotCodec
import ru.ngknn.nibby.data.local.model.SnapshotContent
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.session.SessionLease
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import java.time.Instant

/** Правила загрузки и проверки одной проекции */
internal data class ReadSpec<D, T>(
    val query: ReadQuery,
    val cache: SnapshotCodec<D>?,
    val asOf: (T) -> Instant?,
    val call: suspend (RequestAttempt, PageRequest?) -> Response<D>,
    val map: (D, PageRequest?) -> T,
    val omit: (T, Set<Int>) -> T = { value, _ -> value },
) {
    /** Сохраняет фильтр и размер, начиная выборку с нулевой страницы */
    fun firstPage(): ReadSpec<D, T> = copy(query = query.copy(page = query.page?.copy(offset = 0)))
}

/** Состояние фоновых чтений и выполняемых команд текущего входа */
internal class CacheReadScope {
    val lock = Mutex()
    val changes = MutableStateFlow(ReadScopeState())
    private val receipts = mutableMapOf<CacheKey, Pair<Instant, Long>>()
    private val verifyLocks = mutableMapOf<GroupId, Mutex>()

    /** Объединяет проверку одного членства для разных проекций */
    @Synchronized
    fun verifier(id: GroupId): Mutex = verifyLocks.getOrPut(id, ::Mutex)

    /** Закрывает область до подтверждения доступа */
    fun block(id: GroupId) {
        changes.update {
            it
                .copy(blocked = it.blocked + id, access = it.access + (id to ((it.access[id] ?: 0) + 1)))
                .bumped(setOf(AffectedArea(ReadArea.GROUP_LIST, null)))
        }
    }

    /** Открывает область после проверки либо вступления */
    fun allow(id: GroupId) {
        changes.update {
            val updated = it.copy(blocked = it.blocked - id, lost = it.lost - id, access = it.access + (id to ((it.access[id] ?: 0) + 1)))
            if (id in it.blocked || id in it.lost) updated.bumped(setOf(AffectedArea(ReadArea.GROUP_LIST, null))) else updated
        }
    }

    /** Закрывает область и заставляет перечитать списки групп */
    fun lose(
        id: GroupId,
        error: DomainError,
    ) {
        changes.update {
            it
                .copy(
                    blocked = it.blocked - id,
                    lost = it.lost + (id to error),
                    access = it.access + (id to ((it.access[id] ?: 0) + 1)),
                ).bumped(setOf(AffectedArea(ReadArea.GROUP_LIST, null)))
        }
    }

    /** Откладывает обновление затронутых проекций до результата команды */
    fun start(keys: Set<AffectedArea>) {
        changes.update { it.bumped(keys).copy(pending = it.pending + keys.associateWith { key -> (it.pending[key] ?: 0) + 1 }) }
    }

    /** Возобновляет обновление после завершения всех пересекающихся команд */
    fun finish(keys: Set<AffectedArea>) {
        changes.update {
            val remaining = it.pending.toMutableMap()
            keys.forEach { key ->
                val count = (remaining[key] ?: 1) - 1
                if (count == 0) remaining.remove(key) else remaining[key] = count
            }
            it.bumped(keys).copy(pending = remaining)
        }
    }

    /** Обновляет чтения, область которых стала известна из результата */
    fun bump(keys: Set<AffectedArea>) {
        changes.update { it.bumped(keys) }
    }

    /** Отбрасывает поколения страниц после изменившегося серверного префикса */
    fun advancePages(key: CacheKey) {
        changes.update { state ->
            val versions = state.pages.getOrDefault(key.copy(offset = 0), emptyMap())
            state.copy(
                pages = state.pages + (key.copy(offset = 0) to (versions + (key.offset to (state.pageClock + 1)))),
                pageClock = state.pageClock + 1,
            )
        }
    }

    /** Запоминает монотонное время только для снимка, принятого в этом процессе */
    fun accepted(
        key: CacheKey,
        fetchedAt: Instant,
        receivedAt: Long,
    ) {
        receipts[key] = fetchedAt to receivedAt
    }

    /** Возвращает время, если хранимый снимок совпадает с принятым GET */
    fun receivedAt(
        key: CacheKey,
        fetchedAt: Instant,
    ): Long? = receipts[key]?.takeIf { it.first == fetchedAt }?.second

    private fun ReadScopeState.bumped(keys: Set<AffectedArea>): ReadScopeState =
        copy(revisions = revisions + keys.associateWith { key -> (revisions[key] ?: 0) + 1 })
}

/** Поколения запросов, членства и связанных страниц */
internal data class ReadScopeState(
    val revisions: Map<AffectedArea, Long> = emptyMap(),
    val pending: Map<AffectedArea, Int> = emptyMap(),
    val access: Map<GroupId, Long> = emptyMap(),
    val blocked: Set<GroupId> = emptySet(),
    val lost: Map<GroupId, DomainError> = emptyMap(),
    val pages: Map<CacheKey, Map<Int, Long>> = emptyMap(),
    val pageClock: Long = 0,
) {
    /** Возвращает факторы, влияющие на действительность результата чтения */
    fun revision(
        query: ReadQuery,
        key: CacheKey,
    ): ReadRevision {
        val affected = query.area.affected(query.groupId)
        val earlier = pages[key.copy(offset = 0)]?.filterKeys { it < key.offset }?.values?.maxOrNull()
        return ReadRevision(
            revisions[affected],
            access[query.groupId],
            earlier,
            query.groupId in blocked,
            (pending[affected] ?: 0) > 0,
            lost[query.groupId],
        )
    }
}

/** Группировка чтений по разделу и области */
internal data class AffectedArea(
    val area: ReadArea,
    val group: GroupId?,
)

/** Ключ раздела без группы допустим только для переключателя групп */
internal fun ReadArea.affected(group: GroupId?): AffectedArea? =
    if (this == ReadArea.GROUP_LIST) AffectedArea(this, null) else group?.let { AffectedArea(this, it) }

/** Версия результата с учетом команды, доступа и предшествующих страниц */
internal data class ReadRevision(
    val number: Long?,
    val accessVersion: Long?,
    val earlierPage: Long?,
    val blocked: Boolean,
    val pending: Boolean,
    val lost: DomainError?,
)

/** Ключ выполняющегося запроса внутри конкретного входа */
internal data class ReadAttempt(
    val lease: SessionLease,
    val query: ReadQuery,
    val revision: ReadRevision,
)

/** Подтвержденное чтение с локальной полезной нагрузкой */
internal data class ConfirmedRead<T>(
    val snapshot: ReadSnapshot<T>,
    val content: SnapshotContent?,
)

/** Свежий серверный ответ с монотонным временем для срока свежести */
internal data class FreshSnapshot<T>(
    val snapshot: ReadSnapshot<T>,
    val receivedAt: Long,
    val storageError: DomainError? = null,
)

/** Снимок из Room или состояние ошибки источника */
internal data class LocalRead<T>(
    val snapshot: ReadSnapshot<T>?,
    val invalidated: Boolean = false,
    val error: DomainError? = null,
)

/** Одна загрузка для параллельных наблюдателей */
internal class SharedRead(
    val result: Deferred<Outcome<FreshSnapshot<*>>>,
    var observers: Int = 0,
)

/** Пропускает отмену при ошибке локального Flow */
internal fun <T> Flow<T>.catchLocal(fallback: suspend FlowCollector<T>.() -> Unit): Flow<T> =
    catch {
        if (it is CancellationException) throw it
        fallback()
    }

/** Серверный NOT_FOUND требует проверки принадлежности к группе */
internal fun DomainError.isMissingGroup(): Boolean = this is DomainError.NotFound && remote?.code == "NOT_FOUND"

/** Результат закрывает ранее выданный снимок карточки */
internal fun DomainError.closesSnapshot(): Boolean =
    this is DomainError.Forbidden || this is DomainError.NotFound || this is DomainError.SessionRequired ||
        this is DomainError.SessionExpired || this == DomainError.AccountChanged

/** Возвращает временный отказ вместе с предыдущим подтвержденным значением */
internal fun <T> readFailure(
    error: DomainError,
    previous: ReadSnapshot<T>?,
): ReadState<T> =
    if (previous == null) {
        ReadState.Unavailable(error)
    } else {
        val reason = if (error == DomainError.Offline) StaleReason.OFFLINE else StaleReason.REFRESH_FAILED
        ReadState.Data(previous, Freshness.STALE, reason, error)
    }
