package ru.ngknn.nibby.domain.usecase.auth

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.validation.emailIssue
import ru.ngknn.nibby.domain.validation.normalizeEmail
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Открывает сессию по данным существующего аккаунта */
class LoginUserUseCase(
    private val repository: AuthRepository,
) {
    /** Нормализует почту и возвращает профиль открытой сессии */
    suspend operator fun invoke(input: LoginInput): Outcome<User> {
        val email = normalizeEmail(input.email)
        val issues = listOfNotNull(emailIssue(email), textIssue(input.password, "password", 1..128))
        return validated(issues) { repository.login(LoginInput(email, input.password)) }
    }
}
