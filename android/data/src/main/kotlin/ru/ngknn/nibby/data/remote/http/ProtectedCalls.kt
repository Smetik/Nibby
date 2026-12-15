package ru.ngknn.nibby.data.remote.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import retrofit2.Response
import ru.ngknn.nibby.data.session.AccessToken
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.data.session.SessionLease
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import javax.inject.Inject
import javax.inject.Singleton

/** Выполняет защищенный вызов в пределах одного входа и допускает один повтор после 401 */
@Singleton
internal class ProtectedCalls
    @Inject
    constructor(
        private val sessions: SessionCoordinator,
        private val http: HttpExecutor,
        private val commands: CommandRegistry,
    ) {
        /** Читает данные для указанной сессии */
        suspend fun <D, T> read(
            lease: SessionLease,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D) -> T,
        ): Outcome<T> = run(lease, null, setOf(200), ConflictType.OTHER, call) { map(requireNotNull(it)) }

        /** Проверяет аккаунт и сохраняет идентичность команды для ручного повтора */
        suspend fun <D, T> command(
            lease: SessionLease,
            context: CommandContext,
            statuses: Set<Int>,
            conflict: ConflictType,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D?) -> T,
        ): Outcome<T> {
            if (sessions.leases.value !== lease) return Outcome.Failure(sessions.inactive(lease))
            if (lease.accountId != context.accountId) return Outcome.Failure(DomainError.AccountChanged)
            val command = commands.begin(context) ?: return Outcome.Indeterminate(DomainError.CommandInProgress())
            return try {
                run(lease, command, statuses, conflict, call, map)
            } finally {
                commands.finish(context)
            }
        }

        private suspend fun <D, T> run(
            lease: SessionLease,
            command: CommandCall?,
            statuses: Set<Int>,
            conflict: ConflictType,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D?) -> T,
        ): Outcome<T> =
            coroutineScope {
                val attempts = mutableListOf<RequestAttempt>()
                val work =
                    async {
                        val first = sessions.access(lease)
                        if (first !is Outcome.Success) return@async first.withoutValue()

                        suspend fun send(token: AccessToken): Outcome<T> {
                            val attempt = RequestAttempt({ sessions.bearer(lease, token) }, command)
                            attempts += attempt
                            return http.execute(attempt, command != null, statuses, conflict, call, map)
                        }
                        val result = send(first.value)
                        if (!result.isUnauthenticated()) return@async result
                        val next = sessions.access(lease, first.value)
                        if (next !is Outcome.Success) return@async next.withoutValue()
                        send(next.value).also { if (it.isUnauthenticated()) sessions.reject(lease, next.value) }
                    }
                val onClose = lease.lifetime.invokeOnCompletion { work.cancel() }
                val result =
                    try {
                        work.await()
                    } catch (error: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        if (sessions.leases.value === lease) throw error
                        null
                    } finally {
                        onClose.dispose()
                    }
                if (sessions.leases.value === lease && result != null) {
                    result
                } else {
                    val cause = sessions.inactive(lease)
                    if (command != null && attempts.any { it.started }) Outcome.Indeterminate(cause) else Outcome.Failure(cause)
                }
            }
    }

/** Проверяет машинный код отказа от Bearer */
internal fun Outcome<*>.isUnauthenticated(): Boolean =
    this is Outcome.Failure && error is DomainError.SessionExpired && error.remote?.code == "UNAUTHENTICATED"

private fun Outcome<*>.withoutValue(): Outcome<Nothing> =
    when (this) {
        is Outcome.Failure -> this
        is Outcome.Indeterminate -> this
        is Outcome.Success -> error("Expected an unsuccessful outcome")
    }
