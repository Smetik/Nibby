package ru.ngknn.nibby.data.remote

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.NetworkFixture
import ru.ngknn.nibby.data.command
import ru.ngknn.nibby.data.success
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.GroupDetails
import java.util.UUID

/** Проверяет повтор чтения и закрытие снимков внутри активной подписки */
internal class ReadObservationTest {
    @Test
    fun stripsInvitationFromStaleSnapshotAndClosesLostGroup() =
        runBlocking {
            MockWebServer().use { server ->
                val fixture = NetworkFixture(server.url("/api/v1/"))
                server.enqueue(
                    MockResponse().setBody(
                        """
                        {"accessToken":"access","refreshToken":"refresh","tokenType":"Bearer","expiresIn":900,
                        "user":{"id":"$ID","displayName":"Example","email":"example@example.test"}}
                        """.trimIndent(),
                    ),
                )
                val user = fixture.auth.login(LoginInput("example@example.test", "login-secret")).success()
                val group = GroupId(UUID.fromString(ID))
                server.enqueue(group())
                fixture.groups.selectGroup(group).success()
                server.enqueue(group())
                server.enqueue(MockResponse().setBody("""{"code":"new-invite"}"""))
                server.enqueue(MockResponse().setResponseCode(404).setBody("""{"code":"NOT_FOUND","traceId":"$ID"}"""))
                val states = Channel<ReadState<GroupDetails>>(Channel.UNLIMITED)
                val observation = launch { fixture.groups.observeGroup(group).collect { states.send(it) } }
                try {
                    withTimeout(5_000) {
                        assertEquals(ReadState.Loading, states.receive())
                        val current = states.receive() as ReadState.Data
                        assertEquals(Freshness.CURRENT, current.freshness)
                        assertEquals(InvitationCode("old-invite"), current.snapshot.value.invitationCode)
                        fixture.groups.rotateInvitation(group, user.command()).success()
                        val stale = states.receive() as ReadState.Data
                        assertEquals(Freshness.STALE, stale.freshness)
                        assertNull(stale.snapshot.value.invitationCode)
                        assertTrue((states.receive() as ReadState.Unavailable).error is DomainError.NotFound)
                        assertEquals(ActiveGroup.None, fixture.groups.observeActiveGroup().first())
                    }
                } finally {
                    observation.cancelAndJoin()
                }
            }
        }

    private fun group() =
        MockResponse().setBody(
            """
            {"id":"$ID","name":"Example","currencyCode":"RUB","myRole":"ADMIN",
            "createdAt":"2026-12-15T12:00:00Z","invitationCode":"old-invite"}
            """.trimIndent(),
        )

    private companion object {
        const val ID = "00000000-0000-0000-0000-000000000001"
    }
}
