package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeAuthRepository
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.profile
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.RemoteProblem
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.auth.SignOutReason
import ru.ngknn.nibby.domain.usecase.auth.LoginUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.LogoutUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.auth.RegisterUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.RequestPasswordResetUseCase
import ru.ngknn.nibby.domain.usecase.auth.ResetPasswordUseCase

/** Проверяет ввод, результаты авторизации и состояния сессии */
class AuthUseCasesTest {
    private val repository = FakeAuthRepository()

    /** Регистрация передает нормализованные поля и сохраняет пароль без правок */
    @Test
    fun registersWithNormalizedFields() =
        runTest {
            val password = " secret pass "
            val result = Outcome.Success(profile)
            repository.registerResult = result
            val register = RegisterUserUseCase(repository)

            assertSame(result, register(RegisterInput(" USER@Example.Test ", " Саша ", password)))
            val sent =
                repository.calls.all
                    .single()
                    .arguments
                    .single() as RegisterInput
            assertEquals(profile.email, sent.email)
            assertEquals(profile.displayName, sent.displayName)
            assertEquals(password, sent.password)
            assertFalse(sent.toString().contains(password))

            assertValidation(register(RegisterInput("bad", " ", "short")), "email", "displayName", "password")
            assertEquals(1, repository.calls.all.size)
            val conflict = Outcome.Failure(DomainError.EmailAlreadyUsed(RemoteProblem("EMAIL_EXISTS", id(23))))
            repository.registerResult = conflict
            assertSame(conflict, register(sent))
        }

    /** Вход принимает прежний пароль и различает неверные данные и исход без подтверждения */
    @Test
    fun logsInWithExistingShortPassword() =
        runTest {
            val login = LoginUserUseCase(repository)
            val password = "  old  "
            val input = LoginInput(" USER@Example.test ", password)
            repository.loginResult = Outcome.Success(profile)
            assertEquals(Outcome.Success(profile), login(input))
            val sent =
                repository.calls.all
                    .single()
                    .arguments
                    .single() as LoginInput
            assertEquals(profile.email, sent.email)
            assertEquals(password, sent.password)
            assertFalse(sent.toString().contains(password))

            assertValidation(login(LoginInput("a@example.test", "")), "password")
            assertEquals(1, repository.calls.all.size)
            val denied = Outcome.Failure(DomainError.InvalidCredentials())
            val unknown = Outcome.Indeterminate(DomainError.Timeout)
            for (result in listOf(denied, unknown)) {
                repository.loginResult = result
                assertSame(result, login(input))
            }
        }

    /** Выход различает отзыв сервером, локальное закрытие доступа и ошибку хранения */
    @Test
    fun returnsLogoutResult() =
        runTest {
            val logout = LogoutUserUseCase(repository)
            val results =
                listOf(
                    Outcome.Success(LogoutOutcome.ServerClosed),
                    Outcome.Success(LogoutOutcome.LocalOnly(DomainError.Offline)),
                    Outcome.Failure(DomainError.LocalStorage),
                )
            for (result in results) {
                repository.logoutResult = result
                assertSame(result, logout())
            }
            assertEquals(List(3) { call("logout") }, repository.calls.all)
        }

    /** Поток проводит состояние от восстановления через кеш до закрытия сессии */
    @Test
    fun observesSessionLifecycle() =
        runTest {
            val seen = mutableListOf<SessionState>()
            val pending = SessionState.Restoring
            val cached = SessionState.SignedIn(profile, SessionVerification.Cached(DomainError.Offline))
            val verified = SessionState.SignedIn(profile, SessionVerification.Verified)
            val closed = SessionState.SignedOut(SignOutReason.SESSION_EXPIRED)
            val job =
                backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    ObserveSessionUseCase(repository)().collect { seen += it }
                }
            for (state in listOf(cached, verified, closed)) {
                repository.session.value = state
                testScheduler.runCurrent()
            }
            assertEquals(listOf(pending, cached, verified, closed), seen)
            job.cancel()
        }

    /** Запрос письма передает нормализованный адрес и не отправляет ошибочный адрес */
    @Test
    fun requestsPasswordResetWithNormalizedEmail() =
        runTest {
            repository.requestPasswordResetResult = Outcome.Success(Unit)
            val requestReset = RequestPasswordResetUseCase(repository)

            assertEquals(Outcome.Success(Unit), requestReset(" USER@Example.Test "))
            assertValidation(requestReset("user@invalid"), "email")
            assertEquals(listOf(call("requestPasswordReset", profile.email)), repository.calls.all)
        }

    /** Установка пароля передает секреты как введены и сохраняет отказ по токену */
    @Test
    fun resetsPasswordWithToken() =
        runTest {
            val reset = ResetPasswordUseCase(repository)
            val input = ResetPasswordInput(" reset-token-${"a".repeat(32)} ", " new password ")
            val denied = Outcome.Failure(DomainError.InvalidResetToken())

            repository.resetPasswordResult = Outcome.Success(Unit)
            assertEquals(Outcome.Success(Unit), reset(input))
            repository.resetPasswordResult = denied
            assertSame(denied, reset(input))
            assertValidation(reset(ResetPasswordInput("short", "short")), "token", "newPassword")
            assertEquals(List(2) { call("resetPassword", input) }, repository.calls.all)
            assertFalse(input.toString().contains(input.token))
            assertFalse(input.toString().contains(input.newPassword))
        }
}
