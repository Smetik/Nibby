package ru.ngknn.nibby.data.session

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.MemorySessionStorage
import ru.ngknn.nibby.data.NetworkFixture
import ru.ngknn.nibby.data.command
import ru.ngknn.nibby.data.remote.dto.UserDto
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.success
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.auth.SignOutReason
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Проверяет конкурентный refresh и идентичность повторяемой команды */
internal class SessionAndReplayTest {
    @Test
    fun concurrent401RefreshesOnceAndRepeatsWithSameKeys() =
        runBlocking {
            MockWebServer().use { server ->
                val refreshes = AtomicInteger()
                server.dispatcher =
                    object : Dispatcher() {
                        override fun dispatch(request: RecordedRequest): MockResponse =
                            when (request.path) {
                                "/api/v1/auth/login" -> {
                                    tokens("access-old")
                                }

                                "/api/v1/auth/refresh" -> {
                                    refreshes.incrementAndGet()
                                    tokens("access-new").setBodyDelay(200, TimeUnit.MILLISECONDS)
                                }

                                "/api/v1/groups" -> {
                                    if (request.getHeader("Authorization") == "Bearer access-new") group() else unauthenticated()
                                }

                                else -> {
                                    MockResponse().setResponseCode(404)
                                }
                            }
                    }
                val fixture = NetworkFixture(server.url("/api/v1/"))
                val user = fixture.auth.login(LoginInput("trial@example.test", "login-secret")).success()
                val keys = List(3) { user.command() }
                withTimeout(10_000) {
                    keys.map { key -> async { fixture.groups.create("Sample", key).success() } }.awaitAll()
                }
                assertEquals(1, refreshes.get())
                val requests = List(server.requestCount) { requireNotNull(server.takeRequest(2, TimeUnit.SECONDS)) }
                requests.filter { it.path?.startsWith("/api/v1/auth/") == true }.forEach { assertNull(it.getHeader("Authorization")) }
                val commands = requests.filter { it.path == "/api/v1/groups" }.groupBy { it.getHeader("Idempotency-Key") }
                assertEquals(keys.map { it.commandId.value.toString() }.toSet(), commands.keys)
                commands.values.forEach { attempts ->
                    assertTrue(attempts.size in 1..2)
                    assertEquals(setOf("""{"name":"Sample"}"""), attempts.map { it.body.readUtf8() }.toSet())
                    assertEquals("Bearer access-new", attempts.last().getHeader("Authorization"))
                }
            }
        }

    @Test
    fun requiresExactManualReplayAndRejectsOtherAccount() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(tokens("access-old"))
                server.enqueue(MockResponse().setResponseCode(201).setBody("{}"))
                server.enqueue(group())
                server.enqueue(tokens("access-other", user = OTHER))
                val fixture = NetworkFixture(server.url("/api/v1/"))
                val user = fixture.auth.login(LoginInput("trial@example.test", "login-secret")).success()
                val context = user.command()
                assertEquals(Outcome.Indeterminate(DomainError.Protocol()), fixture.groups.create("Sample", context))
                val changed = fixture.groups.create("Changed", context) as Outcome.Failure
                assertTrue(changed.error is DomainError.CommandKeyConflict)
                assertEquals(
                    "Sample",
                    fixture.groups
                        .create("Sample", context)
                        .success()
                        .name,
                )
                fixture.auth.login(LoginInput("other@example.test", "login-secret")).success()
                assertEquals(Outcome.Failure(DomainError.AccountChanged), fixture.groups.create("Sample", context))
                assertEquals(4, server.requestCount)
                server.takeRequest()
                val first = server.takeRequest()
                val repeated = server.takeRequest()
                assertEquals(first.path, repeated.path)
                assertEquals(first.method, repeated.method)
                assertEquals(first.body.readUtf8(), repeated.body.readUtf8())
                assertEquals(first.getHeader("Idempotency-Key"), repeated.getHeader("Idempotency-Key"))
            }
        }

    @Test
    fun expiredRefreshClosesStoredSession() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val storage = stored(url.toString())
                server.enqueue(problem(401, "INVALID_REFRESH_TOKEN"))
                val fixture = NetworkFixture(url, storage)
                val result =
                    withTimeout(5_000) {
                        fixture.auth.observeSession().first { it is SessionState.SignedOut }
                    }
                assertEquals(SessionState.SignedOut(SignOutReason.SESSION_EXPIRED), result)
                assertNull(storage.read())
            }
        }

    @Test
    fun confirmsRestoredSessionWithProtectedProfile() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                server.enqueue(tokens("access-restored"))
                server.enqueue(MockResponse().setBody("""{"id":"$USER","displayName":"Updated","email":"trial@example.test"}"""))
                val fixture = NetworkFixture(url, stored(url.toString()))

                val state =
                    withTimeout(5_000) {
                        fixture.auth.observeSession().first { it is SessionState.SignedIn }
                    } as SessionState.SignedIn

                assertEquals(SessionVerification.Verified, state.verification)
                assertEquals("Updated", state.user.displayName)
                assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
                assertEquals("/api/v1/me", server.takeRequest().path)
            }
        }

    @Test
    fun offlineRestoreRetainsProfileAndLogoutRemovesIt() =
        runBlocking {
            MockWebServer().use { server ->
                val url = server.url("/api/v1/")
                val storage = stored(url.toString())
                val fixture = NetworkFixture(url, storage, NetworkStatus { false })
                val state =
                    withTimeout(
                        5_000,
                    ) { fixture.auth.observeSession().first { it is SessionState.SignedIn } } as SessionState.SignedIn
                assertEquals(SessionVerification.Cached(DomainError.Offline), state.verification)
                assertEquals(UUID.fromString(USER), state.user.id.value)
                assertEquals(LogoutOutcome.LocalOnly(DomainError.Offline), fixture.auth.logout().success())
                assertNull(storage.read())
                assertEquals(0, server.requestCount)
            }
        }

    @Test
    fun second401DoesNotLoopAndInvalidCredentialsDoNotRefresh() =
        runBlocking {
            MockWebServer().use { server ->
                server.enqueue(problem(401, "INVALID_CREDENTIALS"))
                server.enqueue(tokens("access-old"))
                server.enqueue(unauthenticated())
                server.enqueue(tokens("access-new"))
                server.enqueue(unauthenticated())
                val fixture = NetworkFixture(server.url("/api/v1/"))
                val input = LoginInput("trial@example.test", "login-secret")
                assertTrue((fixture.auth.login(input) as Outcome.Failure).error is DomainError.InvalidCredentials)
                val user = fixture.auth.login(input).success()
                val result = fixture.groups.create("Sample", user.command()) as Outcome.Failure
                assertTrue(result.error is DomainError.SessionExpired)
                assertEquals(5, server.requestCount)
            }
        }

    private fun stored(environment: String) =
        MemorySessionStorage(StoredSession(environment, "saved-refresh", UserDto(USER, "Example", "trial@example.test")))

    private fun tokens(
        access: String,
        user: String = USER,
    ) = MockResponse().setBody(
        """{"accessToken":"$access","refreshToken":"saved-refresh","tokenType":"Bearer","expiresIn":900,
            "user":{"id":"$user","displayName":"Example","email":"trial@example.test"}}""",
    )

    private fun group() =
        MockResponse()
            .setResponseCode(201)
            .setBody("""{"id":"$GROUP","name":"Sample","currencyCode":"RUB","myRole":"ADMIN","createdAt":"2026-12-15T12:00:00Z"}""")

    private fun unauthenticated() = problem(401, "UNAUTHENTICATED")

    private fun problem(
        status: Int,
        code: String,
    ) = MockResponse().setResponseCode(status).setBody("""{"code":"$code","traceId":"$GROUP"}""")

    private companion object {
        const val USER = "00000000-0000-0000-0000-000000000001"
        const val OTHER = "00000000-0000-0000-0000-000000000002"
        const val GROUP = "00000000-0000-0000-0000-000000000003"
    }
}
