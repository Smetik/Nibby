package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.repository.AuthRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeAuthRepository : AuthRepository {
    val calls = Calls()
    val session: MutableStateFlow<SessionState> = MutableStateFlow(SessionState.Restoring)
    var registerResult: Outcome<User> = Outcome.Failure(DomainError.Offline)
    var loginResult: Outcome<User> = Outcome.Failure(DomainError.Offline)
    var logoutResult: Outcome<LogoutOutcome> = Outcome.Failure(DomainError.Offline)
    var requestPasswordResetResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)
    var resetPasswordResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)

    override fun observeSession(): Flow<SessionState> {
        calls.record("observeSession")
        return session
    }

    override suspend fun register(input: RegisterInput): Outcome<User> {
        calls.record("register", input)
        return registerResult
    }

    override suspend fun login(input: LoginInput): Outcome<User> {
        calls.record("login", input)
        return loginResult
    }

    override suspend fun logout(): Outcome<LogoutOutcome> {
        calls.record("logout")
        return logoutResult
    }

    override suspend fun requestPasswordReset(email: String): Outcome<Unit> {
        calls.record("requestPasswordReset", email)
        return requestPasswordResetResult
    }

    override suspend fun resetPassword(input: ResetPasswordInput): Outcome<Unit> {
        calls.record("resetPassword", input)
        return resetPasswordResult
    }
}
