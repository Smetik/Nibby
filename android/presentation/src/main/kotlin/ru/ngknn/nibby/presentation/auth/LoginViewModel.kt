package ru.ngknn.nibby.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.usecase.auth.LoginUserUseCase
import javax.inject.Inject

internal data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: DomainError? = null,
) {
    override fun toString(): String = "LoginUiState(submitting=$submitting)"
}

/** Хранит поля входа в памяти и передает проверку данных доменному сценарию */
@HiltViewModel
internal class LoginViewModel
    @Inject
    constructor(
        private val login: LoginUserUseCase,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(LoginUiState())
        val state = mutableState.asStateFlow()

        /** Обновляет адрес и сбрасывает предыдущую ошибку */
        fun changeEmail(email: String) = mutableState.update { it.copy(email = email, error = null) }

        /** Обновляет пароль в памяти и сбрасывает предыдущую ошибку */
        fun changePassword(password: String) = mutableState.update { it.copy(password = password, error = null) }

        /** Отправляет ровно одну попытку входа за раз */
        fun submit() {
            val input = state.value
            if (input.submitting) return
            mutableState.value = input.copy(submitting = true, error = null)
            viewModelScope.launch {
                when (val result = login(LoginInput(input.email, input.password))) {
                    is Outcome.Success -> mutableState.update { it.copy(password = "") }
                    is Outcome.Failure -> mutableState.update { it.copy(submitting = false, error = result.error) }
                    is Outcome.Indeterminate -> mutableState.update { it.copy(submitting = false, error = result.cause) }
                }
            }
        }
    }
