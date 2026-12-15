package ru.ngknn.nibby.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ru.ngknn.nibby.data.local.db.CacheKey
import ru.ngknn.nibby.data.local.db.SnapshotStore
import ru.ngknn.nibby.data.local.model.ACCOUNT_SCOPE
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedAccess
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.local.settings.ActiveGroupPreferences
import ru.ngknn.nibby.data.remote.http.NetworkAvailability
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.domain.model.GroupId
import java.time.Instant

/** Хранилище для тестов поведения репозитория без Android API */
internal class TestSnapshotStore : SnapshotStore {
    private val rows = MutableStateFlow<Map<CacheKey, CachedSnapshot>>(emptyMap())
    private val access = MutableStateFlow<Map<Pair<CacheAccount, String>, CachedAccess>>(emptyMap())

    override fun observe(key: CacheKey): Flow<CachedSnapshot?> =
        rows
            .map {
                if (access.value[key.account() to key.scopeId] == CachedAccess.AVAILABLE) it[key] else null
            }.distinctUntilChanged()

    override suspend fun expectsPage(key: CacheKey): Boolean =
        key.offset <= 0 ||
            rows.value.any { (current, value) ->
                current.family() == key.family() && value.content.nextOffset == key.offset && value.invalidatedAt == null
            }

    override suspend fun priorItems(key: CacheKey): Set<String> =
        rows.value
            .filterKeys { it.family() == key.family() && it.offset < key.offset }
            .values
            .flatMap { it.content.items }
            .map { it.id }
            .toSet()

    override suspend fun save(
        snapshot: CachedSnapshot,
        confirmedGroups: List<String>,
    ): Boolean {
        val key = snapshot.key
        if (!expectsPage(key) || access.value[key.account() to key.scopeId] == CachedAccess.VERIFY_REQUIRED) return false
        markAccess(key.account(), key.scopeId, CachedAccess.AVAILABLE)
        confirmedGroups.forEach {
            if (access(key.account(), it) == null) markAccess(key.account(), it, CachedAccess.AVAILABLE)
        }
        rows.value = rows.value.filterKeys { it.family() != key.family() || it.offset <= key.offset } + (key to snapshot)
        return true
    }

    override suspend fun drop(key: CacheKey) {
        rows.value -= key
    }

    override suspend fun invalidate(
        account: CacheAccount,
        scope: String,
        area: String,
    ) {
        rows.value =
            rows.value.mapValues { (key, value) ->
                if (key.account() == account && key.scopeId == scope && key.kind.startsWith("$area/")) {
                    value.copy(invalidatedAt = Instant.now())
                } else {
                    value
                }
            }
    }

    override suspend fun access(
        account: CacheAccount,
        scope: String,
    ): CachedAccess? = access.value[account to scope]

    override fun available(account: CacheAccount): Flow<Set<String>> =
        access
            .map { entries ->
                entries
                    .filter { it.key.first == account && it.value == CachedAccess.AVAILABLE }
                    .keys
                    .map { it.second }
                    .toSet()
            }.distinctUntilChanged()

    override suspend fun awaitingVerification(account: CacheAccount): Set<String> =
        access.value
            .filter { it.key.first == account && it.value == CachedAccess.VERIFY_REQUIRED }
            .keys
            .map { it.second }
            .toSet()

    override suspend fun markAccess(
        account: CacheAccount,
        scope: String,
        access: CachedAccess,
    ) {
        this.access.value += (account to scope) to access
    }

    override suspend fun removeGroup(
        account: CacheAccount,
        scope: String,
    ) {
        access.value -= account to scope
        rows.value =
            rows.value.filterKeys { it.account() != account || it.scopeId != scope }.mapValues { (key, value) ->
                if (key.account() == account && key.scopeId == ACCOUNT_SCOPE) {
                    value.copy(
                        content = value.content.copy(items = value.content.items.filterNot { it.id == scope }),
                        invalidatedAt = Instant.now(),
                    )
                } else {
                    value
                }
            }
    }

    override suspend fun removeAccount(account: CacheAccount) {
        rows.value = rows.value.filterKeys { it.account() != account }
        access.value = access.value.filterKeys { it.first != account }
    }

    override suspend fun retain(account: CacheAccount?) {
        rows.value = rows.value.filterKeys { it.account() == account }
        access.value = access.value.filterKeys { it.first == account }
    }

    private fun CacheKey.account() = CacheAccount(environmentId, accountId)

    private fun CacheKey.family() = copy(offset = 0)
}

/** Выбор группы для JVM-тестов */
internal class TestActiveGroups : ActiveGroupPreferences {
    private val selected = MutableStateFlow<Pair<CacheAccount, GroupId>?>(null)

    override fun observe(account: CacheAccount): Flow<GroupId?> = selected.map { it?.takeIf { it.first == account }?.second }

    override suspend fun select(
        account: CacheAccount,
        groupId: GroupId,
    ) {
        selected.value = account to groupId
    }

    override suspend fun clearGroup(
        account: CacheAccount,
        groupId: GroupId,
    ) {
        if (selected.value == (account to groupId)) selected.value = null
    }

    override suspend fun retain(account: CacheAccount?) {
        if (selected.value?.first != account) selected.value = null
    }
}

/** Переключаемая сеть для тестов повторного чтения */
internal class TestNetwork(
    initial: NetworkAvailability,
) : NetworkStatus {
    val state = MutableStateFlow(initial)

    override fun isConnected(): Boolean = state.value != NetworkAvailability.OFFLINE

    override fun observe(): Flow<NetworkAvailability> = state
}
