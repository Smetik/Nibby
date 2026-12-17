package ru.ngknn.nibby.presentation

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.usecase.auth.LoginUserUseCase
import ru.ngknn.nibby.presentation.auth.LoginViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val auth = FakeAuthRepository()
    private val viewModel = LoginViewModel(LoginUserUseCase(auth))

    @After
    fun clear() = viewModel.viewModelScope.cancel()

    @Test
    fun reportsInvalidInputThenClearsErrorOnEdit() =
        runTest {
            viewModel.submit()
            runCurrent()
            assertTrue(viewModel.state.value.error is DomainError.Validation)
            viewModel.changeEmail(account.email)
            assertNull(viewModel.state.value.error)
        }

    @Test
    fun preventsParallelLoginAndClearsPasswordAfterSuccess() =
        runTest {
            var calls = 0
            val response = CompletableDeferred<Outcome<User>>()
            auth.loginCall = {
                calls++
                assertEquals(account.email, it.email)
                response.await()
            }
            viewModel.changeEmail(" ${account.email.uppercase()} ")
            viewModel.changePassword("password")
            viewModel.submit()
            viewModel.submit()
            runCurrent()
            assertEquals(1, calls)
            assertTrue(viewModel.state.value.submitting)
            response.complete(Outcome.Success(account))
            runCurrent()
            assertEquals("", viewModel.state.value.password)
        }

    @Test
    fun leavesFormAvailableAfterUncertainNetworkResponse() =
        runTest {
            auth.loginCall = { Outcome.Indeterminate(DomainError.Timeout) }
            viewModel.changeEmail(account.email)
            viewModel.changePassword("password")
            viewModel.submit()
            runCurrent()
            assertEquals(DomainError.Timeout, viewModel.state.value.error)
            assertFalse(viewModel.state.value.submitting)
        }
}
