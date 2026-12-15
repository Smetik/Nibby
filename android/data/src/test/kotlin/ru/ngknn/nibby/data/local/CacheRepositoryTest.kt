package ru.ngknn.nibby.data.local

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.NetworkFixture
import ru.ngknn.nibby.data.TestActiveGroups
import ru.ngknn.nibby.data.TestNetwork
import ru.ngknn.nibby.data.TestSnapshotStore
import ru.ngknn.nibby.data.command
import ru.ngknn.nibby.data.remote.http.NetworkAvailability
import ru.ngknn.nibby.data.success
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import java.util.UUID

/** Проверяет политику страниц и закрытие области при неизвестном исходе команды */
internal class CacheRepositoryTest {
    @Test
    fun unknownDeleteDoesNotOpenCachedGroupAfterRestart() =
        runBlocking {
            MockWebServer().use { server ->
                val base = server.url("/api/v1/")
                val cache = TestSnapshotStore()
                val choice = TestActiveGroups()
                val network = TestNetwork(NetworkAvailability.CONNECTED)
                val fixture = NetworkFixture(base, network = network, cache = cache, activeGroups = choice)
                server.enqueue(tokens())
                val user = fixture.auth.login(LoginInput("trial@example.test", "login-secret")).success()
                val group = GroupId(UUID.fromString(GROUP))
                server.enqueue(details())
                fixture.groups.selectGroup(group).success()
                server.enqueue(details())
                withTimeout(5_000) { fixture.groups.observeGroup(group).first { it is ReadState.Data } }
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
                val result = fixture.groups.delete(group, user.command())
                assertTrue(result is Outcome.Indeterminate)
                network.state.value = NetworkAvailability.OFFLINE
                val restored = NetworkFixture(base, fixture.storage, network, cache, choice)
                assertEquals(ActiveGroup.None, restored.groups.observeActiveGroup().first())
                val offline = withTimeout(5_000) { restored.groups.observeGroup(group).first { it !is ReadState.Loading } }
                assertTrue(offline is ReadState.Unavailable)
            }
        }

    @Test
    fun savesPagePrefixWithDistinctFiltersAndDeduplicatesOverlappingRows() =
        runBlocking {
            MockWebServer().use { server ->
                val network = TestNetwork(NetworkAvailability.CONNECTED)
                val fixture = NetworkFixture(server.url("/api/v1/"), network = network)
                server.enqueue(tokens())
                fixture.auth.login(LoginInput("trial@example.test", "login-secret")).success()
                server.enqueue(page(listOf(item(GROUP)), 1))
                server.enqueue(page(listOf(item(GROUP), item(OTHER)), null))
                withTimeout(5_000) { fixture.groups.observeGroups(PageRequest(2, 0)).first { it is ReadState.Data } }
                val next =
                    withTimeout(5_000) {
                        fixture.groups.observeGroups(PageRequest(2, 1)).first { it is ReadState.Data }
                    } as ReadState.Data
                assertEquals(
                    listOf(OTHER),
                    next.snapshot.value.items
                        .map { it.id.value.toString() },
                )
                assertTrue(next.snapshot.value.isLastPage)
                network.state.value = NetworkAvailability.OFFLINE
                val small =
                    withTimeout(5_000) { fixture.groups.observeGroups(PageRequest(1, 0)).first { it !is ReadState.Loading } }
                assertTrue(small is ReadState.Unavailable)
                val saved =
                    withTimeout(
                        5_000,
                    ) { fixture.groups.observeGroups(PageRequest(2, 1)).first { it !is ReadState.Loading } } as ReadState.Data
                assertEquals(StaleReason.OFFLINE, saved.staleReason)
                assertEquals(
                    listOf(OTHER),
                    saved.snapshot.value.items
                        .map { it.id.value.toString() },
                )
            }
        }

    private fun details() = MockResponse().setBody(item(GROUP).dropLast(1) + ""","invitationCode":"test-code"}""")

    private fun page(
        rows: List<String>,
        next: Int?,
    ) = MockResponse().setBody("""{"items":[${rows.joinToString()}],"nextOffset":$next,"asOf":"$TIME"}""")

    private fun item(id: String) = """{"id":"$id","name":"Example","currencyCode":"RUB","myRole":"ADMIN","createdAt":"$TIME"}"""

    private fun tokens() =
        MockResponse().setBody(
            """{"accessToken":"fake-access","refreshToken":"fake-refresh","tokenType":"Bearer","expiresIn":900,
                "user":{"id":"$USER","displayName":"Example","email":"trial@example.test"}}""",
        )

    private companion object {
        const val GROUP = "00000000-0000-0000-0000-000000000001"
        const val USER = "00000000-0000-0000-0000-000000000002"
        const val OTHER = "00000000-0000-0000-0000-000000000003"
        const val TIME = "2026-12-15T12:00:00Z"
    }
}
