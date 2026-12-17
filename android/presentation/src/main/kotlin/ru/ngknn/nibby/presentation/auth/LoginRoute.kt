package ru.ngknn.nibby.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyTextField
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

@Composable
internal fun LoginRoute(
    onRegister: () -> Unit,
    onReset: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    LoginScreen(state, viewModel::changeEmail, viewModel::changePassword, onRegister, onReset) {
        focus.clearFocus()
        viewModel.submit()
    }
}

@Composable
internal fun LoginScreen(
    state: LoginUiState,
    onEmail: (String) -> Unit,
    onPassword: (String) -> Unit,
    onRegister: () -> Unit,
    onReset: () -> Unit,
    onSubmit: () -> Unit,
) {
    var passwordVisible by remember { mutableStateOf(false) }
    val compactHeight = !currentWindowAdaptiveInfo().windowSizeClass.isHeightAtLeastBreakpoint(480)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NibbySpacing.screen),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(if (compactHeight) NibbySpacing.small else 80.dp))
        if (!compactHeight) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(26.dp)) {
                Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.nibby_ic_fridge), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(NibbySpacing.extraLarge))
        }
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(R.string.login_tagline),
            modifier = Modifier.padding(top = NibbySpacing.small),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(if (compactHeight) NibbySpacing.medium else 54.dp))
        LoginFieldLabel(stringResource(R.string.login_email))
        NibbyTextField(
            value = state.email,
            errorText = state.fieldError("email", state.email.isBlank(), R.string.email_required, R.string.email_invalid),
            onValueChange = onEmail,
            label = stringResource(R.string.login_email),
            modifier = Modifier.fillMaxWidth(),
            placeholder = stringResource(R.string.login_email_placeholder),
            enabled = !state.submitting,
            compact = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        )
        Spacer(Modifier.height(if (compactHeight) NibbySpacing.small else NibbySpacing.extraLarge))
        LoginFieldLabel(stringResource(R.string.login_password))
        NibbyTextField(
            value = state.password,
            onValueChange = onPassword,
            label = stringResource(R.string.login_password),
            modifier = Modifier.fillMaxWidth(),
            errorText = state.fieldError("password", state.password.isEmpty(), R.string.password_required, R.string.password_invalid),
            enabled = !state.submitting,
            compact = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    val icon = if (passwordVisible) R.drawable.nibby_ic_eye_off else R.drawable.nibby_ic_eye
                    val label = if (passwordVisible) R.string.login_hide_password else R.string.login_show_password
                    Icon(painterResource(icon), stringResource(label))
                }
            },
        )
        state.error
            ?.takeUnless {
                it is DomainError.Validation &&
                    it.issues.all { issue ->
                        issue.field in listOf("email", "password")
                    }
            }?.let {
                Text(
                    stringResource(it.messageRes()),
                    Modifier.fillMaxWidth().padding(top = NibbySpacing.small),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        TextButton(onClick = onReset, modifier = Modifier.align(Alignment.End), enabled = !state.submitting) {
            Text(stringResource(R.string.login_forgot_password))
        }
        Spacer(Modifier.height(if (compactHeight) NibbySpacing.small else NibbySpacing.extraLarge))
        NibbyButton(stringResource(R.string.login_action), onSubmit, Modifier.fillMaxWidth(), loading = state.submitting)
        Row(
            modifier = Modifier.padding(vertical = NibbySpacing.large),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.login_no_account), modifier = Modifier.weight(1f, fill = false))
            TextButton(onClick = onRegister, enabled = !state.submitting) { Text(stringResource(R.string.register)) }
        }
    }
}

@Composable
private fun LoginFieldLabel(label: String) {
    Text(
        text = label,
        modifier = Modifier.fillMaxWidth().padding(bottom = NibbySpacing.extraSmall).clearAndSetSemantics {},
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LoginUiState.fieldError(
    field: String,
    empty: Boolean,
    required: Int,
    invalid: Int,
): String? =
    (error as? DomainError.Validation)?.issues?.firstOrNull { it.field == field }?.let {
        stringResource(if (empty) required else invalid)
    }
