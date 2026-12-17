package ru.ngknn.nibby.presentation.flow

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.components.NibbyErrorCard
import ru.ngknn.nibby.presentation.ui.components.NibbyOfflineBanner
import ru.ngknn.nibby.presentation.ui.components.NibbyTextField
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

@Composable
internal fun FlowPage(
    title: String,
    onBack: (() -> Unit)? = null,
    model: ActionViewModel? = null,
    titleAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = model?.actionState?.collectAsStateWithLifecycle()?.value
    BackHandler(enabled = state?.locked == true) {}
    Column(
        Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(NibbySpacing.screen),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
            if (onBack != null) {
                IconButton(onClick = { if (model?.canEdit != false) onBack() }, enabled = state?.locked != true) {
                    Icon(painterResource(R.drawable.nibby_ic_chevron_down), stringResource(R.string.back), Modifier.rotate(90f))
                }
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            titleAction?.invoke()
        }
        content()
    }
}

@Composable
internal fun Submit(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    NibbyButton(text, onClick, Modifier.fillMaxWidth(), enabled = enabled)
}

@Composable
internal fun Option(
    text: String,
    onClick: () -> Unit,
) {
    NibbyButton(text, onClick, Modifier.fillMaxWidth(), variant = NibbyButtonVariant.Secondary)
}

/** Выделяет действие с необратимым результатом */
@Composable
internal fun DestructiveOption(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    NibbyButton(text, onClick, Modifier.fillMaxWidth(), variant = NibbyButtonVariant.Destructive, enabled = enabled)
}

@Composable
internal fun Field(
    label: String,
    value: String,
    change: (String) -> Unit,
    error: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    enabled: Boolean = true,
) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    NibbyTextField(
        value,
        change,
        label,
        Modifier.fillMaxWidth(),
        errorText = error,
        enabled = enabled,
        compact = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    )
}

@Composable
internal fun <T> Choices(
    label: String,
    options: List<T>,
    selected: T?,
    title: @Composable (T) -> String,
    enabled: Boolean = true,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.labelMedium)
    Box {
        LaunchedEffect(enabled) { if (!enabled) open = false }
        NibbyButton(
            if (selected == null) stringResource(R.string.flow_pick) else title(selected),
            { open = true },
            Modifier.fillMaxWidth(),
            enabled = enabled,
            variant = NibbyButtonVariant.Secondary,
        )
        DropdownMenu(expanded = open && enabled, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(title(option)) }, onClick = {
                    open = false
                    onSelect(option)
                })
            }
        }
    }
}

internal val LocalOperationNotice = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun ActionFeedback(
    model: ActionViewModel,
    onDone: (() -> Unit)? = null,
    verify: (suspend () -> Boolean)? = null,
    recoveryHint: String? = null,
    exitToVerify: (() -> Unit)? = null,
    consumeSuccess: Boolean = true,
    showStatus: Boolean = true,
): Boolean {
    val state by model.actionState.collectAsStateWithLifecycle()
    val notify = LocalOperationNotice.current
    val success = stringResource(R.string.flow_done)
    LaunchedEffect(state) {
        if (consumeSuccess && state == ActionState.Done && model.consumeCompletion()) {
            notify(success)
            onDone?.invoke()
        }
    }
    var confirmReview by remember { mutableStateOf(false) }
    val review = { if (verify == null) model.reviewState() else model.reviewState(verify) }
    val editable = !state.locked && (state != ActionState.Done || onDone == null)
    if (!showStatus) return editable
    when (val action = state) {
        ActionState.Idle -> {
            Unit
        }

        ActionState.Done -> {
            Unit
        }

        ActionState.Reviewed -> {
            Text(stringResource(R.string.flow_reviewed))
        }

        is ActionState.Sending -> {
            Text(action.operation.resolve())
            Text(stringResource(R.string.flow_sending))
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        is ActionState.Failed -> {
            Text(stringResource(action.error.messageRes()), color = MaterialTheme.colorScheme.error)
        }

        is ActionState.Uncertain -> {
            Text(stringResource(R.string.flow_uncertain), color = MaterialTheme.colorScheme.error)
            Text(action.operation.resolve())
            Submit(stringResource(R.string.flow_retry_command), onClick = model::retryCommand)
            Option(stringResource(R.string.flow_review)) { confirmReview = true }
        }

        is ActionState.RecoveryRequired -> {
            action.operation?.let { Text(it.resolve()) }
            Text(recoveryHint ?: stringResource(R.string.flow_review_hint))
            if (exitToVerify != null) {
                Option(stringResource(R.string.flow_review_exit), exitToVerify)
            } else if (action.refreshing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                if (action.refreshFailed) Text(stringResource(R.string.flow_review_failed))
                Option(stringResource(R.string.flow_server_refresh), review)
            }
        }
    }
    if (confirmReview) {
        ConfirmAction(stringResource(R.string.flow_review_confirm), { confirmReview = false }, {
            confirmReview = false
            review()
        }) {
            Text(stringResource(R.string.flow_retry_give_up))
        }
    }
    return editable
}

@Composable
internal fun <T> ReadPane(
    flow: StateFlow<ReadState<T>>,
    retry: () -> Unit,
    content: @Composable (T, Boolean) -> Unit,
) {
    val state by flow.collectAsStateWithLifecycle()
    when (val read = state) {
        ReadState.Loading -> {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        is ReadState.Unavailable -> {
            NibbyErrorCard(
                stringResource(R.string.flow_read_failed),
                stringResource(read.error.messageRes()),
                stringResource(R.string.retry),
                retry,
            )
        }

        is ReadState.Data -> {
            val current = read.freshness == Freshness.CURRENT
            if (!current) {
                val title = if (read.staleReason == StaleReason.OFFLINE) R.string.offline else R.string.stale
                NibbyOfflineBanner(stringResource(title), stringResource(R.string.cached_data), onRetry = retry)
            }
            content(read.snapshot.value, current)
        }
    }
}

@Composable
internal fun ConfirmAction(
    title: String,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Column(Modifier.imePadding().verticalScroll(rememberScrollState()), content = content) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.flow_confirm)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.flow_cancel)) } },
    )
}
