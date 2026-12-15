package ru.ngknn.nibby.data

import okhttp3.HttpUrl
import ru.ngknn.nibby.data.local.LocalSessionData
import ru.ngknn.nibby.data.local.db.SnapshotStore
import ru.ngknn.nibby.data.local.settings.ActiveGroupPreferences
import ru.ngknn.nibby.data.remote.api.AccountApi
import ru.ngknn.nibby.data.remote.api.AuthApi
import ru.ngknn.nibby.data.remote.api.BuyoutsApi
import ru.ngknn.nibby.data.remote.api.DebtsApi
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.api.HistoryApi
import ru.ngknn.nibby.data.remote.api.StockApi
import ru.ngknn.nibby.data.remote.http.CommandRegistry
import ru.ngknn.nibby.data.remote.http.HttpExecutor
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.ProtectedCalls
import ru.ngknn.nibby.data.remote.http.httpClient
import ru.ngknn.nibby.data.remote.http.retrofit
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.data.repository.NetworkAuthRepository
import ru.ngknn.nibby.data.repository.NetworkBuyoutRepository
import ru.ngknn.nibby.data.repository.NetworkConsumptionRepository
import ru.ngknn.nibby.data.repository.NetworkHistoryRepository
import ru.ngknn.nibby.data.repository.NetworkHouseholdRepository
import ru.ngknn.nibby.data.repository.NetworkInventoryRepository
import ru.ngknn.nibby.data.repository.NetworkLedgerRepository
import ru.ngknn.nibby.data.repository.NetworkPurchaseRepository
import ru.ngknn.nibby.data.repository.RemoteData
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.data.session.SessionStorage
import ru.ngknn.nibby.data.session.StoredSession
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.CommandId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.User
import java.util.UUID

/** Собирает те же репозитории с подменяемым локальным хранилищем */
internal class NetworkFixture(
    address: HttpUrl,
    val storage: MemorySessionStorage = MemorySessionStorage(),
    val network: NetworkStatus = NetworkStatus { true },
    cache: SnapshotStore = TestSnapshotStore(),
    activeGroups: ActiveGroupPreferences = TestActiveGroups(),
) {
    private val retrofit = retrofit(address, httpClient(address))
    private val authApi = retrofit.create(AuthApi::class.java)
    private val account = retrofit.create(AccountApi::class.java)
    private val http = HttpExecutor(network, wireJson)
    private val local = LocalSessionData(cache, activeGroups)
    val sessions = SessionCoordinator(storage, authApi, http, address, local, network)
    private val protected = ProtectedCalls(sessions, http, CommandRegistry())
    private val groupsApi = retrofit.create(GroupsApi::class.java)
    private val data = RemoteData(sessions, protected, groupsApi, network, local)
    private val stock = retrofit.create(StockApi::class.java)
    val auth = NetworkAuthRepository(authApi, account, sessions, http, protected)
    val groups = NetworkHouseholdRepository(groupsApi, data)
    val inventory = NetworkInventoryRepository(stock, data)
    val purchases = NetworkPurchaseRepository(stock, data)
    val consumption = NetworkConsumptionRepository(stock, data)
    val ledger = NetworkLedgerRepository(retrofit.create(DebtsApi::class.java), data)
    val buyouts = NetworkBuyoutRepository(retrofit.create(BuyoutsApi::class.java), data)
    val history = NetworkHistoryRepository(retrofit.create(HistoryApi::class.java), data)

    /** Загружает подтвержденный профиль */
    suspend fun me() = data.read(account::me) { it.id }
}

/** Проверяет восстановление сессии без Android API */
internal class MemorySessionStorage(
    private var session: StoredSession? = null,
) : SessionStorage {
    override fun read(): StoredSession? = session

    override fun write(session: StoredSession) {
        this.session = session
    }

    override fun clear() {
        session = null
    }
}

/** Создает ключ команды для тестового пользователя */
internal fun User.command(): CommandContext = CommandContext(CommandId(UUID.randomUUID()), id)

/** Извлекает подтвержденный результат с понятной ошибкой теста */
internal fun <T> Outcome<T>.success(): T = (this as? Outcome.Success)?.value ?: error("Expected success, received $this")
