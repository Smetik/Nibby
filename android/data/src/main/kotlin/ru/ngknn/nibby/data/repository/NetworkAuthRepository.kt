package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.transformLatest
import retrofit2.Response
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.remote.api.AccountApi
import ru.ngknn.nibby.data.remote.api.AuthApi
import ru.ngknn.nibby.data.remote.dto.LoginRequestDto
import ru.ngknn.nibby.data.remote.dto.PasswordResetCompleteDto
import ru.ngknn.nibby.data.remote.dto.PasswordResetRequestDto
import ru.ngknn.nibby.data.remote.dto.RegisterRequestDto
import ru.ngknn.nibby.data.remote.dto.TokenPairDto
import ru.ngknn.nibby.data.remote.http.HttpExecutor
import ru.ngknn.nibby.data.remote.http.ProtectedCalls
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.remote.http.isUnauthenticated
import ru.ngknn.nibby.data.session.AccessToken
import ru.ngknn.nibby.data.session.ClosedSession
import ru.ngknn.nibby.data.session.SessionCoordinator
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Открывает, восстанавливает и отзывает учетную сессию */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
internal class NetworkAuthRepository
    @Inject
    constructor(
        private val auth: AuthApi,
        private val account: AccountApi,
        private val sessions: SessionCoordinator,
        private val http: HttpExecutor,
        private val protectedCalls: ProtectedCalls,
    ) : AuthRepository {
        override fun observeSession() =
            sessions.states.transformLatest { state ->
                if (state !is SessionState.SignedIn || state.verification is SessionVerification.Cached) {
                    emit(state)
                } else {
                    val lease = sessions.leases.value ?: return@transformLatest
                    if (lease.accountId != state.user.id) return@transformLatest
                    when (val profile = protectedCalls.read(lease, account::me) { it.toDomain() }) {
                        is Outcome.Success -> {
                            if (profile.value.id == lease.accountId) {
                                emit(state.copy(user = profile.value))
                            } else {
                                sessions.expire(lease)
                            }
                        }

                        is Outcome.Failure -> {
                            when (profile.error) {
                                is DomainError.SessionExpired, is DomainError.Forbidden, is DomainError.NotFound -> sessions.expire(lease)
                                DomainError.AccountChanged, is DomainError.SessionRequired -> Unit
                                else -> emit(state.copy(verification = SessionVerification.Cached(profile.error)))
                            }
                        }

                        is Outcome.Indeterminate -> {
                            emit(state.copy(verification = SessionVerification.Cached(profile.cause)))
                        }
                    }
                }
            }

        override suspend fun register(input: RegisterInput): Outcome<User> =
            startSession(201) { auth.register(it, RegisterRequestDto(input.email, input.displayName, input.password)) }

        override suspend fun login(input: LoginInput): Outcome<User> =
            startSession(200) { auth.login(it, LoginRequestDto(input.email, input.password)) }

        override suspend fun requestPasswordReset(email: String): Outcome<Unit> =
            http.execute(RequestAttempt(), mutation = true, statuses = setOf(202), call = {
                auth.requestPasswordReset(it, PasswordResetRequestDto(email))
            }) {
                requireNotNull(it)
            }

        override suspend fun resetPassword(input: ResetPasswordInput): Outcome<Unit> {
            sessions.ready()
            val lease = sessions.leases.value
            val result =
                http.execute(
                    RequestAttempt(),
                    mutation = true,
                    statuses = setOf(204),
                    call = { auth.resetPassword(it, PasswordResetCompleteDto(input.token, input.newPassword)) },
                    map = {},
                )
            if (lease != null && result is Outcome.Success) {
                protectedCalls.read(lease, account::me) { require(it.toDomain().id == lease.accountId) }
            }
            return result
        }

        override suspend fun logout(): Outcome<LogoutOutcome> =
            when (val closed = sessions.close()) {
                is Outcome.Success -> Outcome.Success(revoke(closed.value))
                is Outcome.Failure -> closed
                is Outcome.Indeterminate -> closed
            }

        private suspend fun startSession(
            status: Int,
            call: suspend (RequestAttempt) -> Response<TokenPairDto>,
        ): Outcome<User> {
            val ticket = sessions.beginLogin()
            return when (
                val result =
                    http.execute(RequestAttempt(), mutation = true, statuses = setOf(status), call = call) {
                        sessions.tokens(requireNotNull(it))
                    }
            ) {
                is Outcome.Success -> sessions.install(ticket, result.value)
                is Outcome.Failure -> result
                is Outcome.Indeterminate -> result
            }
        }

        private suspend fun revoke(closed: ClosedSession): LogoutOutcome {
            val saved = closed.stored ?: return LogoutOutcome.ServerClosed
            val token = closed.token
            if (token != null && token.isUsable()) {
                val first = sendLogout(token)
                if (!first.isUnauthenticated()) return logoutResult(first)
            }
            return when (val result = sessions.refreshStored(saved)) {
                is Outcome.Success -> {
                    logoutResult(sendLogout(result.value.access))
                }

                is Outcome.Indeterminate -> {
                    LogoutOutcome.LocalOnly(result.cause)
                }

                is Outcome.Failure -> {
                    if (result.error is DomainError.SessionExpired && result.error.remote?.code == "INVALID_REFRESH_TOKEN") {
                        LogoutOutcome.ServerClosed
                    } else {
                        LogoutOutcome.LocalOnly(result.error)
                    }
                }
            }
        }

        private suspend fun sendLogout(token: AccessToken): Outcome<Unit> =
            http.execute(RequestAttempt({ token.value }), mutation = true, statuses = setOf(204), call = account::logout, map = {})

        private fun logoutResult(result: Outcome<Unit>): LogoutOutcome =
            when (result) {
                is Outcome.Success -> LogoutOutcome.ServerClosed
                is Outcome.Failure -> LogoutOutcome.LocalOnly(result.error)
                is Outcome.Indeterminate -> LogoutOutcome.LocalOnly(result.cause)
            }
    }
