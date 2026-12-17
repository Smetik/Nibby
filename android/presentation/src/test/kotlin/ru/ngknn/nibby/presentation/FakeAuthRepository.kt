package ru.ngknn.nibby.presentation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.repository.AuthRepository

internal class FakeAuthRepository : AuthRepository {
    val session = MutableStateFlow<SessionState>(SessionState.Restoring)
    var loginCall: suspend (LoginInput) -> Outcome<User> = { error("Unexpected call") }

    override fun observeSession(): Flow<SessionState> = session

    override suspend fun register(input: RegisterInput): Outcome<User> = error("Unexpected call")

    override suspend fun login(input: LoginInput): Outcome<User> = loginCall(input)

    override suspend fun logout(): Outcome<LogoutOutcome> = error("Unexpected call")

    override suspend fun requestPasswordReset(email: String): Outcome<Unit> = error("Unexpected call")

    override suspend fun resetPassword(input: ResetPasswordInput): Outcome<Unit> = error("Unexpected call")
}
