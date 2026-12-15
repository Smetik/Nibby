package ru.ngknn.nibby.domain.usecase.auth

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.validation.emailIssue
import ru.ngknn.nibby.domain.validation.normalizeEmail
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Проверяет форму регистрации и открывает сессию */
class RegisterUserUseCase(
    private val repository: AuthRepository,
) {
    /** Проверяет имя, почту и пароль, затем возвращает профиль открытой сессии */
    suspend operator fun invoke(input: RegisterInput): Outcome<User> {
        val email = normalizeEmail(input.email)
        val displayName = input.displayName.trim()
        val issues =
            listOfNotNull(
                emailIssue(email),
                textIssue(displayName, "displayName", 1..80),
                textIssue(input.password, "password", 12..128),
            )
        return validated(issues) { repository.register(RegisterInput(email, displayName, input.password)) }
    }
}
