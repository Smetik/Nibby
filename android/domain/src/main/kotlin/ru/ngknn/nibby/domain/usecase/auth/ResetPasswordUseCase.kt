package ru.ngknn.nibby.domain.usecase.auth

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Устанавливает новый пароль по токену */
class ResetPasswordUseCase(
    private val repository: AuthRepository,
) {
    /** Проверяет формат токена и нового пароля перед отправкой */
    suspend operator fun invoke(input: ResetPasswordInput): Outcome<Unit> {
        val issues =
            listOfNotNull(
                textIssue(input.token, "token", 32..256),
                textIssue(input.newPassword, "newPassword", 12..128),
            )
        return validated(issues) { repository.resetPassword(input) }
    }
}
