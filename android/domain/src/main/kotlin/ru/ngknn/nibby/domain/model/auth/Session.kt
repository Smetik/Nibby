package ru.ngknn.nibby.domain.model.auth

import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.UserId

/** Подтвержденный профиль текущего аккаунта */
data class User(
    val id: UserId,
    val displayName: String,
    val email: String,
)

/** Данные регистрации со скрытым в диагностике паролем */
class RegisterInput(
    val email: String,
    val displayName: String,
    val password: String,
)

/** Данные входа со скрытым в диагностике паролем */
class LoginInput(
    val email: String,
    val password: String,
)

/** Ссылка восстановления и новый пароль, скрытые в диагностике */
class ResetPasswordInput(
    val token: String,
    val newPassword: String,
)

/** Состояние текущей сессии для навигации и доступа к данным */
sealed interface SessionState {
    /** Проверяется ранее сохраненная сессия */
    data object Restoring : SessionState

    /** Закрытые данные недоступны */
    data class SignedOut(
        val reason: SignOutReason,
    ) : SessionState

    /** Доступен профиль того же аккаунта */
    data class SignedIn(
        val user: User,
        val verification: SessionVerification,
    ) : SessionState
}

/** Причина отсутствия активной сессии */
enum class SignOutReason { NO_SESSION, LOGGED_OUT, SESSION_EXPIRED }

/** Результат проверки сессии сервером */
sealed interface SessionVerification {
    /** Сервер подтвердил сессию */
    data object Verified : SessionVerification

    /** Доступен ранее подтвержденный профиль при временном сбое проверки */
    data class Cached(
        val cause: DomainError,
    ) : SessionVerification
}

/** Подтверждение закрытия доступа после выхода */
sealed interface LogoutOutcome {
    /** Локальный доступ закрыт, отзыв сессии подтвержден */
    data object ServerClosed : LogoutOutcome

    /** Локальный доступ закрыт, подтверждение отзыва не получено */
    data class LocalOnly(
        val cause: DomainError,
    ) : LogoutOutcome
}
