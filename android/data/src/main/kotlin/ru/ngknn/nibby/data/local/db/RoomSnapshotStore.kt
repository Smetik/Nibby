package ru.ngknn.nibby.data.local.db

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ru.ngknn.nibby.data.local.model.ACCOUNT_SCOPE
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedAccess
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.local.model.GROUPS_KIND
import ru.ngknn.nibby.data.local.model.SnapshotContent
import ru.ngknn.nibby.data.local.model.SnapshotItem
import java.time.Instant
import javax.inject.Inject

/** Локальный источник подтвержденных снимков и состояния их областей */
internal interface SnapshotStore {
    /** Наблюдает карточку или страницу, включая сохраненный пустой результат */
    fun observe(key: CacheKey): Flow<CachedSnapshot?>

    /** Проверяет связь страницы с предыдущим серверным смещением */
    suspend fun expectsPage(key: CacheKey): Boolean

    /** Читает идентификаторы ранее просмотренных страниц того же фильтра */
    suspend fun priorItems(key: CacheKey): Set<String>

    /** Заменяет снимок и при необходимости подтверждает новые области */
    suspend fun save(
        snapshot: CachedSnapshot,
        confirmedGroups: List<String> = emptyList(),
    ): Boolean

    /** Удаляет отдельный снимок */
    suspend fun drop(key: CacheKey)

    /** Помечает раздел устаревшим */
    suspend fun invalidate(
        account: CacheAccount,
        scope: String,
        area: String,
    )

    /** Помечает вместе все разделы, которых касается серверная команда */
    suspend fun invalidate(
        account: CacheAccount,
        areas: Map<String, Set<String>>,
    ) {
        areas.forEach { (scope, names) -> names.forEach { invalidate(account, scope, it) } }
    }

    /** Читает сохраненную отметку доступа */
    suspend fun access(
        account: CacheAccount,
        scope: String,
    ): CachedAccess?

    /** Наблюдает набор разрешенных групп */
    fun available(account: CacheAccount): Flow<Set<String>>

    /** Читает группы, ожидающие серверной проверки доступа */
    suspend fun awaitingVerification(account: CacheAccount): Set<String>

    /** Закрывает область до проверки либо подтверждает право чтения */
    suspend fun markAccess(
        account: CacheAccount,
        scope: String,
        access: CachedAccess,
    )

    /** Удаляет данные группы вместе со ссылками на нее */
    suspend fun removeGroup(
        account: CacheAccount,
        scope: String,
    )

    /** Удаляет снимки завершившего сессию аккаунта */
    suspend fun removeAccount(account: CacheAccount)

    /** Оставляет данные только восстановленного аккаунта */
    suspend fun retain(account: CacheAccount?)
}

/** Выполняет замены страниц и очистку дерева в транзакциях Room */
internal class RoomSnapshotStore
    @Inject
    constructor(
        private val db: NibbyCacheDatabase,
    ) : SnapshotStore {
        private val scopes = db.scopeDao()
        private val snapshots = db.snapshotDao()

        override fun observe(key: CacheKey): Flow<CachedSnapshot?> =
            snapshots
                .observe(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset)
                .map { rows ->
                    val head = rows.firstOrNull()?.snapshot ?: return@map null
                    val items =
                        rows.mapNotNull { row ->
                            row.itemId?.let { SnapshotItem(it, requireNotNull(row.payload)) }
                        }
                    CachedSnapshot(
                        key,
                        SnapshotContent(head.headerPayload, items, head.nextOffset),
                        Instant.parse(head.fetchedAt),
                        head.serverAsOf?.let(Instant::parse),
                        head.invalidatedAt?.let(Instant::parse),
                        head.payloadVersion,
                    )
                }.distinctUntilChanged()

        override suspend fun expectsPage(key: CacheKey): Boolean =
            key.offset <= 0 ||
                snapshots.expectsPage(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset)

        override suspend fun priorItems(key: CacheKey): Set<String> =
            if (key.offset <= 0) {
                emptySet()
            } else {
                snapshots.priorItems(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset).toSet()
            }

        override suspend fun save(
            snapshot: CachedSnapshot,
            confirmedGroups: List<String>,
        ): Boolean {
            val key = snapshot.key
            val content = snapshot.content
            require(
                content.items
                    .map { it.id }
                    .toSet()
                    .size == content.items.size,
            )
            require(content.nextOffset == null || content.nextOffset > key.offset)
            return db.withTransaction {
                if (!expectsPage(key)) return@withTransaction false
                val account = CacheAccount(key.environmentId, key.accountId)
                addAvailableScope(account, key.scopeId)
                if (access(account, key.scopeId) != CachedAccess.AVAILABLE) return@withTransaction false
                confirmedGroups.forEach { addAvailableScope(account, it) }
                snapshots.upsert(
                    CacheSnapshotEntity(
                        key,
                        snapshot.fetchedAt.toString(),
                        snapshot.serverAsOf?.toString(),
                        content.nextOffset,
                        snapshot.payloadVersion,
                        content.header,
                        snapshot.invalidatedAt?.toString(),
                    ),
                )
                snapshots.deleteItems(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset)
                snapshots.insertItems(
                    content.items.mapIndexed {
                        position,
                        item,
                        ->
                        CacheSnapshotItemEntity(key, item.id, position, item.payload)
                    },
                )
                if (key.offset >= 0) {
                    snapshots.deleteTail(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset)
                }
                true
            }
        }

        override suspend fun drop(key: CacheKey) =
            snapshots.delete(key.environmentId, key.accountId, key.scopeId, key.kind, key.queryKey, key.offset)

        override suspend fun invalidate(
            account: CacheAccount,
            scope: String,
            area: String,
        ) = snapshots.invalidate(account.environmentId, account.accountId, scope, "$area/", Instant.now().toString())

        override suspend fun invalidate(
            account: CacheAccount,
            areas: Map<String, Set<String>>,
        ) {
            db.withTransaction {
                val at = Instant.now().toString()
                areas.forEach { (scope, names) ->
                    names.forEach { snapshots.invalidate(account.environmentId, account.accountId, scope, "$it/", at) }
                }
            }
        }

        override suspend fun access(
            account: CacheAccount,
            scope: String,
        ): CachedAccess? = scopes.access(account.environmentId, account.accountId, scope)?.let(CachedAccess::valueOf)

        override fun available(account: CacheAccount): Flow<Set<String>> =
            scopes.available(account.environmentId, account.accountId).map { it.toSet() }.distinctUntilChanged()

        override suspend fun awaitingVerification(account: CacheAccount): Set<String> =
            scopes.awaitingVerification(account.environmentId, account.accountId).toSet()

        override suspend fun markAccess(
            account: CacheAccount,
            scope: String,
            access: CachedAccess,
        ) {
            db.withTransaction {
                scopes.addAccount(CacheAccountEntity(account.environmentId, account.accountId))
                scopes.setScope(CacheScopeEntity(account.environmentId, account.accountId, scope, access.name))
            }
        }

        override suspend fun removeGroup(
            account: CacheAccount,
            scope: String,
        ) {
            db.withTransaction {
                scopes.delete(account.environmentId, account.accountId, scope)
                snapshots.removeGroupItem(account.environmentId, account.accountId, GROUPS_KIND, scope)
                invalidate(account, ACCOUNT_SCOPE, "GROUP_LIST")
            }
        }

        override suspend fun removeAccount(account: CacheAccount) = scopes.deleteAccount(account.environmentId, account.accountId)

        override suspend fun retain(account: CacheAccount?) {
            if (account == null) scopes.clear() else scopes.retain(account.environmentId, account.accountId)
        }

        private suspend fun addAvailableScope(
            account: CacheAccount,
            scope: String,
        ) {
            scopes.addAccount(CacheAccountEntity(account.environmentId, account.accountId))
            scopes.addScope(CacheScopeEntity(account.environmentId, account.accountId, scope, CachedAccess.AVAILABLE.name))
        }
    }
