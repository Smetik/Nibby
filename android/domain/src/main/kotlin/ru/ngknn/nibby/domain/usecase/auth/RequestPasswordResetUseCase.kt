package ru.ngknn.nibby.domain.usecase.auth

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.validation.emailIssue
import ru.ngknn.nibby.domain.validation.normalizeEmail
import ru.ngknn.nibby.domain.validation.validated

/** Запрашивает письмо восстановления */
class RequestPasswordResetUseCase(
    private val repository: AuthRepository,
) {
    /** Передает проверенную почту и возвращает нейтральное подтверждение приема запроса */
    suspend operator fun invoke(email: String): Outcome<Unit> {
        val normalizedEmail = normalizeEmail(email)
        return validated(listOfNotNull(emailIssue(normalizedEmail))) { repository.requestPasswordReset(normalizedEmail) }
    }
}
