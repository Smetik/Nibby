package ru.ngknn.nibby.presentation.auth

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.firstOrNull
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.FieldIssue
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.usecase.auth.LogoutUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.auth.RegisterUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.RequestPasswordResetUseCase
import ru.ngknn.nibby.domain.usecase.auth.ResetPasswordUseCase
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.Choices
import ru.ngknn.nibby.presentation.flow.ConfirmAction
import ru.ngknn.nibby.presentation.flow.DestructiveOption
import ru.ngknn.nibby.presentation.flow.Field
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.SummaryCard
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode
import javax.inject.Inject

/** Отправляет команды учетной записи и управляет проверкой результата */
@HiltViewModel
internal class AccountViewModel
    @Inject
    constructor(
        saved: SavedStateHandle,
        private val session: ObserveSessionUseCase,
        private val register: RegisterUserUseCase,
        private val request: RequestPasswordResetUseCase,
        private val reset: ResetPasswordUseCase,
        private val logout: LogoutUserUseCase,
    ) : ActionViewModel(session, saved) {
        /** Проверяет подтверждение пароля и регистрирует аккаунт */
        fun register(
            email: String,
            name: String,
            password: String,
            repeated: String,
        ) {
            if (password != repeated) return fail(mismatch())
            authenticate(UiText(R.string.account_create)) { register(RegisterInput(email, name, password)) }
        }

        /** Запрашивает письмо восстановления для указанного адреса */
        fun request(email: String) = authenticate(UiText(R.string.account_send_link)) { request.invoke(email) }

        /** Сохраняет новый пароль по токену из письма */
        fun reset(
            token: String,
            password: String,
            repeated: String,
        ) {
            if (password != repeated) return fail(mismatch())
            authenticate(UiText(R.string.account_save_password)) { reset(ResetPasswordInput(token.trim(), password)) }
        }

        /** Завершает текущую сессию */
        fun logout() = authenticate(UiText(R.string.account_log_out)) { logout.invoke() }

        override suspend fun verifyState(): Boolean {
            val state = session().firstOrNull { it != SessionState.Restoring }
            return state is SessionState.SignedIn && state.verification == SessionVerification.Verified
        }
    }

internal fun mismatch(): DomainError =
    DomainError.Validation.create(
        listOf(FieldIssue("repeat", "MISMATCH")),
        ValidationOrigin.LOCAL,
    )

@Composable
internal fun RegisterScreen(
    onBack: () -> Unit,
    model: AccountViewModel = hiltViewModel(),
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val state by model.actionState.collectAsStateWithLifecycle()
    FlowPage(stringResource(R.string.register), onBack, model) {
        Text(stringResource(R.string.account_intro))
        Field(stringResource(R.string.account_name), name, {
            name = it
        }, model.fieldError("displayName", stringResource(R.string.account_name_error)), enabled = !state.locked)
        Field(stringResource(R.string.login_email), email, {
            email = it
        }, model.fieldError("email", stringResource(R.string.account_email_error)), KeyboardType.Email, enabled = !state.locked)
        Field(
            stringResource(R.string.login_password),
            password,
            { password = it },
            model.fieldError("password", stringResource(R.string.account_password_rule)),
            secret = true,
            enabled = !state.locked,
        )
        Field(stringResource(R.string.account_password_confirm), repeated, {
            repeated = it
        }, model.fieldError("repeat", stringResource(R.string.account_password_mismatch)), secret = true, enabled = !state.locked)
        val idle =
            ActionFeedback(
                model,
                recoveryHint = stringResource(R.string.account_verify_registration),
                exitToVerify = onBack,
            )
        Submit(stringResource(R.string.account_create), idle) { model.register(email, name, password, repeated) }
    }
}

@Composable
internal fun PasswordRequestScreen(
    onBack: () -> Unit,
    onToken: () -> Unit,
    model: AccountViewModel = hiltViewModel(),
) {
    var email by remember { mutableStateOf("") }
    val state by model.actionState.collectAsStateWithLifecycle()
    FlowPage(
        if (state ==
            ActionState.Done
        ) {
            stringResource(R.string.account_email_sent)
        } else {
            stringResource(R.string.password_reset)
        },
        onBack,
        model,
    ) {
        if (state == ActionState.Done) {
            Text(stringResource(R.string.account_email_delivery))
        } else {
            Text(stringResource(R.string.account_email_hint))
            Field(stringResource(R.string.login_email), email, {
                email = it
            }, model.fieldError("email", stringResource(R.string.account_email_error)), KeyboardType.Email, enabled = !state.locked)
            val idle =
                ActionFeedback(
                    model,
                    recoveryHint = stringResource(R.string.account_verify_email),
                    exitToVerify = onToken,
                )
            Submit(stringResource(R.string.account_send_link), idle) { model.request(email) }
        }
        if (!state.locked) Option(stringResource(R.string.account_have_token), onToken)
    }
}

@Composable
internal fun ResetPasswordScreen(
    onBack: () -> Unit,
    onLogin: () -> Unit,
    model: AccountViewModel = hiltViewModel(),
) {
    var token by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    val state by model.actionState.collectAsStateWithLifecycle()
    FlowPage(stringResource(R.string.account_new_password), onBack, model) {
        Field(stringResource(R.string.account_token), token, {
            token = it
        }, model.fieldError("token", stringResource(R.string.account_token_error)), enabled = !state.locked)
        Field(stringResource(R.string.account_new_password), password, {
            password = it
        }, model.fieldError("newPassword", stringResource(R.string.account_password_rule)), secret = true, enabled = !state.locked)
        Field(stringResource(R.string.account_password_confirm), repeated, {
            repeated = it
        }, model.fieldError("repeat", stringResource(R.string.account_password_mismatch)), secret = true, enabled = !state.locked)
        val idle =
            ActionFeedback(
                model,
                onLogin,
                recoveryHint = stringResource(R.string.account_verify_password),
                exitToVerify = onLogin,
            )
        Submit(stringResource(R.string.account_save_password), idle) { model.reset(token, password, repeated) }
    }
}

@Composable
internal fun ProfileScreen(
    mode: NibbyThemeMode,
    onTheme: (NibbyThemeMode) -> Unit,
    onBack: () -> Unit,
    model: AccountViewModel = hiltViewModel(),
) {
    val user by model.user.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    FlowPage(stringResource(R.string.account_profile), onBack, model) {
        user?.let {
            SummaryCard {
                Text(it.displayName, style = MaterialTheme.typography.titleLarge)
                Text(it.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Choices(stringResource(R.string.theme_label), NibbyThemeMode.entries, mode, {
            when (it) {
                NibbyThemeMode.System -> stringResource(R.string.theme_system)
                NibbyThemeMode.Light -> stringResource(R.string.theme_light)
                NibbyThemeMode.Dark -> stringResource(R.string.theme_dark)
            }
        }, onSelect = onTheme)
        if (ActionFeedback(model)) DestructiveOption(stringResource(R.string.account_log_out)) { confirm = true }
        if (confirm) {
            ConfirmAction(stringResource(R.string.account_log_out_confirm), { confirm = false }, {
                confirm = false
                model.logout()
            })
        }
    }
}

@Composable
private fun AccountViewModel.fieldError(
    key: String,
    message: String,
): String? {
    val state by actionState.collectAsStateWithLifecycle()
    val error = (state as? ActionState.Failed)?.error as? DomainError.Validation
    return message.takeIf { error?.issues?.any { issue -> issue.field == key } == true }
}
