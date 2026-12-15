package ru.ngknn.nibby.data.local

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.ngknn.nibby.data.local.db.SnapshotStore
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.settings.ActiveGroupPreferences
import javax.inject.Inject
import javax.inject.Singleton

/** Сериализует очистку области аккаунта и короткие записи репозиториев */
@Singleton
internal class LocalSessionData
    @Inject
    constructor(
        val snapshots: SnapshotStore,
        val activeGroup: ActiveGroupPreferences,
    ) {
        private val lock = Mutex()
        private var prepared = false
        private var owner: CacheAccount? = null
        private var erase: CacheAccount? = null

        /** Закрывает прежнюю область и готовит кеш до публикации новой сессии */
        suspend fun activate(account: CacheAccount?) {
            lock.withLock {
                if (owner != account) {
                    erase = owner ?: erase
                    owner = account
                    prepared = false
                }
                prepare()
            }
        }

        /** Проверяет владельца и живую сессию под той же блокировкой, что и очистка */
        suspend fun <T> access(
            account: CacheAccount,
            isCurrent: () -> Boolean,
            action: suspend () -> T,
        ): T? =
            lock.withLock {
                if (owner != account || !isCurrent()) return@withLock null
                prepare()
                action()
            }

        private suspend fun prepare() {
            if (prepared) return
            erase?.let {
                snapshots.removeAccount(it)
                activeGroup.retain(null)
                erase = null
            }
            snapshots.retain(owner)
            activeGroup.retain(owner)
            prepared = true
        }
    }
