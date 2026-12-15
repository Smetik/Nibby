package ru.ngknn.nibby.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.data.local.db.MIGRATION_1_2
import ru.ngknn.nibby.data.local.db.NibbyCacheDatabase
import ru.ngknn.nibby.data.local.db.RoomSnapshotStore
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedAccess
import ru.ngknn.nibby.data.local.settings.StoredActiveGroup
import ru.ngknn.nibby.data.remote.api.AccountApi
import ru.ngknn.nibby.data.remote.api.AuthApi
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.http.CommandRegistry
import ru.ngknn.nibby.data.remote.http.HttpExecutor
import ru.ngknn.nibby.data.remote.http.NetworkAvailability
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.ProtectedCalls
import ru.ngknn.nibby.data.remote.http.httpClient
import ru.ngknn.nibby.data.remote.http.retrofit
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.data.repository.NetworkAuthRepository
import ru.ngknn.nibby.data.repository.NetworkHouseholdRepository
import ru.ngknn.nibby.data.repository.RemoteData
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.data.session.SessionStorage
import ru.ngknn.nibby.data.session.StoredSession
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.CommandId
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import java.io.File
import java.util.UUID

/** Проверяет холодное офлайн-чтение тем же сетевым репозиторием с реальной Room */
@RunWith(AndroidJUnit4::class)
internal class OfflineRepositoryTest {
    @Test
    fun restoresSnapshotsOfflineThenRefreshesAndClearsOnLogout() =
        runBlocking {
            MockWebServer().use { server ->
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val name = "offline-groups-${UUID.randomUUID()}"
                val file = File(context.cacheDir, "$name.preferences_pb")
                val base = server.url("/api/v1/")
                val secrets = MemorySecrets()
                val network = ToggleNetwork()
                var preferencesJob = SupervisorJob()

                fun openDb() = Room.databaseBuilder(context, NibbyCacheDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
                val id = GroupId(UUID.fromString(GROUP_ID))
                try {
                    server.enqueue(tokens())
                    server.enqueue(groupPage("Before restart"))
                    server.enqueue(groupDetails("Before restart"))
                    openDb().useDatabase { db ->
                        val client = Client(base, secrets, network, db, preferences(file, preferencesJob))
                        assertTrue(client.auth.login(LoginInput("offline@example.test", "Fake-password")) is Outcome.Success)
                        val current = client.groups.observeGroups(PageRequest()).data(Freshness.CURRENT)
                        assertTrue(current.snapshot.isPersisted)
                        assertEquals(
                            "Before restart",
                            current.snapshot.value.items
                                .single()
                                .name,
                        )
                        assertTrue(client.groups.selectGroup(id) is Outcome.Success)
                    }
                    preferencesJob.cancelAndJoin()
                    preferencesJob = SupervisorJob()
                    network.setOnline(false)
                    openDb().useDatabase { db ->
                        val client = Client(base, secrets, network, db, preferences(file, preferencesJob))
                        val states = client.groups.observeGroups(PageRequest())
                        val offline = states.data(Freshness.STALE)
                        assertEquals(StaleReason.OFFLINE, offline.staleReason)
                        assertEquals(
                            "Before restart",
                            offline.snapshot.value.items
                                .single()
                                .name,
                        )
                        assertEquals(
                            ActiveGroup.Selected(id),
                            withTimeout(5_000) {
                                client.groups.observeActiveGroup().first { it is ActiveGroup.Selected }
                            },
                        )
                        assertEquals(3, server.requestCount)
                        val groupCommand = CommandContext(CommandId(UUID.randomUUID()), requireNotNull(secrets.value).user.toDomainId())
                        assertEquals(Outcome.Failure(DomainError.Offline), client.groups.delete(id, groupCommand))
                        val refreshed = async { states.data(Freshness.CURRENT) }
                        server.enqueue(tokens())
                        server.enqueue(groupPage("After reconnect"))
                        network.setOnline(true)
                        assertEquals(
                            "After reconnect",
                            refreshed
                                .await()
                                .snapshot.value.items
                                .single()
                                .name,
                        )
                        network.setOnline(false)
                        assertTrue(client.auth.logout() is Outcome.Success)
                        assertEquals(ActiveGroup.None, client.groups.observeActiveGroup().first())
                        assertTrue(withTimeout(5_000) { states.first { it is ReadState.Unavailable } } is ReadState.Unavailable)
                        val account = CacheAccount(base.toString(), USER_ID)
                        assertTrue(RoomSnapshotStore(db).available(account).first().isEmpty())
                    }
                } finally {
                    preferencesJob.cancelAndJoin()
                    context.deleteDatabase(name)
                    file.delete()
                }
            }
        }

    /** Скрывает группу с сохраненным VERIFY_REQUIRED при холодном чтении списка */
    @Test
    fun hidesGroupAwaitingVerificationInCachedListAfterRestart() =
        runBlocking {
            MockWebServer().use { server ->
                val context = InstrumentationRegistry.getInstrumentation().targetContext
                val name = "offline-verification-${UUID.randomUUID()}"
                val file = File(context.cacheDir, "$name.preferences_pb")
                val base = server.url("/api/v1/")
                val secrets = MemorySecrets()
                val network = ToggleNetwork()
                val page = PageRequest(limit = 2)
                val pending = group("Pending verification")
                val visible = group("Available", OTHER_GROUP_ID)
                var preferencesJob = SupervisorJob()

                fun openDb() = Room.databaseBuilder(context, NibbyCacheDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
                try {
                    server.enqueue(tokens())
                    server.enqueue(MockResponse().setBody("""{"items":[$pending,$visible],"nextOffset":2,"asOf":"$TIME"}"""))
                    openDb().useDatabase { db ->
                        val client = Client(base, secrets, network, db, preferences(file, preferencesJob))
                        assertTrue(client.auth.login(LoginInput("offline@example.test", "Fake-password")) is Outcome.Success)
                        val current = client.groups.observeGroups(page).data(Freshness.CURRENT)
                        assertTrue(current.snapshot.isPersisted)
                        val cached = current.snapshot.value
                        assertEquals(listOf("Pending verification", "Available"), cached.items.map { it.name })
                        RoomSnapshotStore(db).markAccess(CacheAccount(base.toString(), USER_ID), GROUP_ID, CachedAccess.VERIFY_REQUIRED)
                    }
                    preferencesJob.cancelAndJoin()
                    preferencesJob = SupervisorJob()
                    network.setOnline(false)
                    openDb().useDatabase { db ->
                        val restarted = Client(base, secrets, network, db, preferences(file, preferencesJob))
                        val offline = restarted.groups.observeGroups(page).data(Freshness.STALE)
                        assertEquals(StaleReason.OFFLINE, offline.staleReason)
                        val cached = offline.snapshot.value
                        assertEquals(listOf("Available"), cached.items.map { it.name })
                        assertEquals(2, cached.nextOffset)
                        assertEquals(2, server.requestCount)
                    }
                } finally {
                    preferencesJob.cancelAndJoin()
                    context.deleteDatabase(name)
                    file.delete()
                }
            }
        }

    private suspend fun <T> Flow<ReadState<T>>.data(freshness: Freshness): ReadState.Data<T> =
        withTimeout(10_000) { first { it is ReadState.Data && it.freshness == freshness } as ReadState.Data<T> }

    private fun preferences(
        file: File,
        job: Job,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO), produceFile = { file })

    private fun tokens() =
        MockResponse().setBody(
            """{"accessToken":"fake-access","refreshToken":"fake-refresh","tokenType":"Bearer","expiresIn":900,
                "user":{"id":"$USER_ID","displayName":"Example","email":"offline@example.test"}}""",
        )

    private fun groupPage(name: String) = MockResponse().setBody("""{"items":[${group(name)}],"nextOffset":null,"asOf":"$TIME"}""")

    private fun groupDetails(name: String) = MockResponse().setBody(group(name).dropLast(1) + ""","invitationCode":"test-code"}""")

    private fun group(
        name: String,
        id: String = GROUP_ID,
    ) = """{"id":"$id","name":"$name","currencyCode":"RUB","myRole":"ADMIN","createdAt":"$TIME"}"""

    private class Client(
        environment: HttpUrl,
        secrets: SessionStorage,
        network: NetworkStatus,
        db: NibbyCacheDatabase,
        preferences: DataStore<Preferences>,
    ) {
        private val retrofit = retrofit(environment, httpClient(environment))
        private val api = retrofit.create(GroupsApi::class.java)
        private val authApi = retrofit.create(AuthApi::class.java)
        private val account = retrofit.create(AccountApi::class.java)
        private val http = HttpExecutor(network, wireJson)
        private val local = LocalSessionData(RoomSnapshotStore(db), StoredActiveGroup(preferences))
        private val session = SessionCoordinator(secrets, authApi, http, environment, local, network)
        private val protected = ProtectedCalls(session, http, CommandRegistry())
        val auth = NetworkAuthRepository(authApi, account, session, http, protected)
        val groups = NetworkHouseholdRepository(api, RemoteData(session, protected, api, network, local))
    }

    private class ToggleNetwork : NetworkStatus {
        private val state = MutableStateFlow(NetworkAvailability.CONNECTED)

        override fun isConnected(): Boolean = state.value != NetworkAvailability.OFFLINE

        override fun observe(): Flow<NetworkAvailability> = state

        fun setOnline(online: Boolean) {
            state.value = if (online) NetworkAvailability.CONNECTED else NetworkAvailability.OFFLINE
        }
    }

    private class MemorySecrets : SessionStorage {
        var value: StoredSession? = null

        override fun read(): StoredSession? = value

        override fun write(session: StoredSession) {
            value = session
        }

        override fun clear() {
            value = null
        }
    }

    private fun ru.ngknn.nibby.data.remote.dto.UserDto.toDomainId() =
        ru.ngknn.nibby.domain.model
            .UserId(UUID.fromString(id))

    private companion object {
        const val GROUP_ID = "00000000-0000-0000-0000-000000000001"
        const val USER_ID = "00000000-0000-0000-0000-000000000002"
        const val OTHER_GROUP_ID = "00000000-0000-0000-0000-000000000003"
        const val TIME = "2026-12-15T12:15:30Z"
    }
}
