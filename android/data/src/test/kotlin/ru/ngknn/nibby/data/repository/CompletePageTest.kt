package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import ru.ngknn.nibby.data.NetworkFixture
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.success
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.auth.LoginInput

class CompletePageTest {
    @Test
    fun keepsPersistedListIfLaterPageOfRefreshFails() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(
                    MockResponse().setBody(
                        """{"accessToken":"access","refreshToken":"refresh","tokenType":"Bearer","expiresIn":900,
                            "user":{"id":"00000000-0000-0000-0000-000000000001","displayName":"Example","email":"a@example.test"}}""",
                    ),
                )
                val fixture = NetworkFixture(server.url("/api/v1/"))
                fixture.auth.login(LoginInput("a@example.test", "login-secret")).success()
                server.enqueue(groupPage("Home", 2, nextOffset = 1))
                server.enqueue(groupPage("Cabin", 3, nextOffset = null))
                val current =
                    withTimeout(5_000) {
                        fixture.groups.observeAllGroups().first { it is ReadState.Data && it.freshness == Freshness.CURRENT }
                    } as ReadState.Data
                assertTrue(current.snapshot.isPersisted)
                assertEquals(
                    listOf("Home", "Cabin"),
                    current.snapshot.value.items
                        .map { it.name },
                )

                server.enqueue(groupPage("Updated", 2, nextOffset = 1))
                server.enqueue(MockResponse().setResponseCode(503).setBody("{}"))
                val cached =
                    withTimeout(5_000) {
                        fixture.groups.observeAllGroups().first { it is ReadState.Data && it.staleReason == StaleReason.REFRESH_FAILED }
                    } as ReadState.Data
                assertEquals(current.snapshot, cached.snapshot)
            }
        }

    @Test
    fun retainsServerOrderDeduplicatesAndUsesEarliestTimestamp() =
        runTest {
            val offsets = mutableListOf<Int>()
            val firstTime = "2026-12-15T13:00:00Z"
            val earlierTime = "2026-12-15T12:59:59Z"
            val result =
                readCompletePage(
                    RequestAttempt(),
                    call = { _, request ->
                        offsets += request.offset
                        when (request.offset) {
                            0 -> Response.success(PageDto(listOf(4, 2), 8, firstTime))
                            else -> Response.success(PageDto(listOf(2, 1), null, earlierTime))
                        }
                    },
                    id = { it },
                    map = { it },
                ).body()
            assertEquals(listOf(0, 8), offsets)
            assertEquals(listOf(4, 2, 1), result?.items)
            assertEquals(earlierTime, result?.asOf)
            assertNull(result?.nextOffset)
        }

    @Test
    fun doesNotReturnPartialSnapshotOnLaterPageFailure() =
        runTest {
            val unavailable = Response.error<PageDto<Int>>(503, "{}".toResponseBody())
            val result =
                readCompletePage(
                    RequestAttempt(),
                    call = { _, request ->
                        if (request.offset == 0) Response.success(PageDto(listOf(4), 1, "2026-12-15T13:00:00Z")) else unavailable
                    },
                    id = { it },
                    map = { it },
                )
            assertSame(unavailable, result)
            assertNull(result.body())
        }

    private fun groupPage(
        name: String,
        id: Int,
        nextOffset: Int?,
    ) = MockResponse().setBody(
        """{"items":[{"id":"00000000-0000-0000-0000-00000000000$id","name":"$name","currencyCode":"RUB",
                "myRole":"ADMIN","createdAt":"2026-12-15T13:00:00Z"}],"nextOffset":$nextOffset,"asOf":"2026-12-15T13:00:00Z"}""",
    )
}
