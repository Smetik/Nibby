package ru.ngknn.nibby.domain.usecase.auth

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.repository.AuthRepository

/** Закрывает сессию и сообщает о подтверждении серверного отзыва */
class LogoutUserUseCase(
    private val repository: AuthRepository,
) {
    /** Закрывает локальный доступ и возвращает статус отзыва серверной сессии */
    suspend operator fun invoke(): Outcome<LogoutOutcome> = repository.logout()
}
