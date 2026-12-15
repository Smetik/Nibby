package ru.ngknn.nibby.data.remote

import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.remote.api.AccountApi
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.dto.GroupCreateDto
import ru.ngknn.nibby.data.remote.http.ConflictType
import ru.ngknn.nibby.data.remote.http.HttpExecutor
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.remote.http.httpClient
import ru.ngknn.nibby.data.remote.http.problemError
import ru.ngknn.nibby.data.remote.http.retrofit
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.domain.model.ConflictState
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Проверяет границы отправки, статусы и безопасную диагностику */
internal class HttpExecutorTest {
    @Test
    fun offlineFailsBeforeCallingRetrofit() =
        runBlocking {
            val http = HttpExecutor(NetworkStatus { false }, wireJson)
            val result = http.execute<String, Unit>(RequestAttempt(), true, setOf(201), call = { error("Offline") }, map = {})
            assertEquals(Outcome.Failure(DomainError.Offline), result)
        }

    @Test
    fun malformedSuccessIsProtocolButMutationRemainsUncertain() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val retrofit = retrofit(url, httpClient(url))
                val account = retrofit.create(AccountApi::class.java)
                val groups = retrofit.create(GroupsApi::class.java)
                val http = HttpExecutor(NetworkStatus { true }, wireJson)
                server.enqueue(MockResponse().setBody("{}"))
                server.enqueue(MockResponse().setResponseCode(201).setBody("{}"))
                val read = http.execute(RequestAttempt(), false, setOf(200), call = account::me) { requireNotNull(it) }
                val command =
                    http.execute(
                        RequestAttempt(),
                        true,
                        setOf(201),
                        call = { groups.create(it, KEY, GroupCreateDto("Sample")) },
                    ) { requireNotNull(it) }
                assertEquals(Outcome.Failure(DomainError.Protocol()), read)
                assertEquals(Outcome.Indeterminate(DomainError.Protocol()), command)
            }
        }

    @Test
    fun handlesHtml503WithoutPhysicalRetryAndLimitsErrorBody() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val api = retrofit(url, httpClient(url)).create(GroupsApi::class.java)
                val http = HttpExecutor(NetworkStatus { true }, wireJson)
                server.enqueue(MockResponse().setResponseCode(503).addHeader("Retry-After", "0").setBody("<html>Unavailable</html>"))
                server.enqueue(MockResponse().setResponseCode(502).setBody("x".repeat(90_000)))
                repeat(2) {
                    val result =
                        http.execute(
                            RequestAttempt(),
                            true,
                            setOf(201),
                            call = { api.create(it, KEY, GroupCreateDto("Example")) },
                        ) {}
                    assertEquals(Outcome.Indeterminate(DomainError.ServerFailure()), result)
                }
                assertEquals(2, server.requestCount)
            }
        }

    @Test
    fun timeoutAfterHeadersLeavesCommandUncertainAndReadIsFailure() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")

                fun client() = retrofit(url, httpClient(url, callSeconds = 2, readSeconds = 1)).create(GroupsApi::class.java)
                val readApi = client()
                val commandApi = client()
                val http = HttpExecutor(NetworkStatus { true }, wireJson)
                repeat(2) { server.enqueue(MockResponse().setHeadersDelay(3, TimeUnit.SECONDS).setBody("{}")) }
                val read = http.execute(RequestAttempt(), false, setOf(200), call = { readApi.groups(it, 20, 0) }) {}
                val command =
                    http.execute(
                        RequestAttempt(),
                        true,
                        setOf(201),
                        call = { commandApi.create(it, KEY, GroupCreateDto("Example")) },
                    ) {}
                assertEquals(Outcome.Failure(DomainError.Timeout), read)
                assertEquals(Outcome.Indeterminate(DomainError.Timeout), command)
                assertEquals(2, server.requestCount)
            }
        }

    @Test
    fun cancellationIsPropagatedAndDoesNotTriggerAnotherRequest() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val api = retrofit(url, httpClient(url)).create(GroupsApi::class.java)
                val http = HttpExecutor(NetworkStatus { true }, wireJson)
                server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
                val job =
                    async(kotlinx.coroutines.Dispatchers.IO) {
                        http.execute(RequestAttempt(), false, setOf(200), call = { api.groups(it, 20, 0) }) {}
                    }
                assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
                job.cancelAndJoin()
                assertTrue(job.isCancelled)
                assertEquals(1, server.requestCount)
            }
        }

    @Test
    fun logsSafeOperationMetadataOnly() =
        runBlocking {
            val logs = mutableListOf<String>()
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val api = retrofit(url, httpClient(url, debug = true, writeLog = logs::add)).create(GroupsApi::class.java)
                val http = HttpExecutor(NetworkStatus { true }, wireJson)
                server.enqueue(
                    MockResponse()
                        .setResponseCode(429)
                        .addHeader("Retry-After", "7")
                        .setBody("""{"code":"RATE_LIMITED","message":"secret@example.test","traceId":"$KEY"}"""),
                )
                val result =
                    http.execute(
                        RequestAttempt({ "bearer-secret" }),
                        true,
                        setOf(201),
                        call = { api.create(it, "body-secret-key", GroupCreateDto("group-secret")) },
                    ) {}
                assertEquals(7L, (((result as Outcome.Failure).error) as DomainError.RateLimited).retryAfterSeconds)
                val line = logs.single()
                assertTrue(line.contains("GroupsApi.create status=429"))
                assertTrue(line.contains("traceId=$KEY"))
                listOf("bearer-secret", "body-secret-key", "group-secret", "secret@example.test", "/api/").forEach {
                    assertFalse(line.contains(it))
                }
            }
        }

    @Test
    fun mapsPersistedConflictFactsAndRetryAfter() {
        val mapped =
            problemError(
                409,
                wireJson.decodeFromString(
                    """
                    {"code":"DEBT_CHANGED","traceId":"$KEY","current":{"resourceId":"$KEY","state":"REJECTED",
                    "currentVersion":3,"currentDebtMinor":5000000000}}
                    """.trimIndent(),
                ),
                null,
                ConflictType.DEBT,
            ) as DomainError.DebtChanged
        val facts = requireNotNull(mapped.current)
        assertEquals(UUID.fromString(KEY), facts.resourceId)
        assertEquals(ConflictState.Debt(DebtOperationState.REJECTED), facts.state)
        assertEquals(ResourceVersion(3), facts.currentVersion)
        assertEquals(MoneyMinor(5_000_000_000), facts.currentDebt)
        val delayed = problemError(429, null, "Wed, 21 Oct 2015 07:28:00 GMT", ConflictType.OTHER) as DomainError.RateLimited
        assertEquals(0L, delayed.retryAfterSeconds)
        assertEquals(DomainError.RateLimited(5), problemError(429, null, "invalid", ConflictType.OTHER))
    }

    private companion object {
        const val KEY = "00000000-0000-0000-0000-000000000001"
    }
}
