package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.User

/**
 * Сессия аккаунта, восстановление доступа и публикация профиля
 *
 * Токены и проверка сессии принадлежат реализации. Поток закрывает доступ при смене аккаунта или отзыве сессии
 */
interface AuthRepository {
    /** Наблюдает состояние сессии приложения */
    fun observeSession(): Flow<SessionState>

    /** Открывает сессию после регистрации и сохранения ее данных */
    suspend fun register(input: RegisterInput): Outcome<User>

    /** Открывает сессию после входа и сохранения ее данных */
    suspend fun login(input: LoginInput): Outcome<User>

    /** Закрывает локальный доступ и сообщает, подтвержден ли отзыв сессии */
    suspend fun logout(): Outcome<LogoutOutcome>

    /** Запрашивает письмо без раскрытия наличия аккаунта */
    suspend fun requestPasswordReset(email: String): Outcome<Unit>

    /** Устанавливает пароль по токену и обновляет состояние сессии */
    suspend fun resetPassword(input: ResetPasswordInput): Outcome<Unit>
}
