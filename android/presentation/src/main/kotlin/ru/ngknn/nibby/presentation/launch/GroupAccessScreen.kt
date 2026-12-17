package ru.ngknn.nibby.presentation.launch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.components.NibbyErrorCard
import ru.ngknn.nibby.presentation.ui.components.NibbyOfflineBanner
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

@Composable
internal fun BootstrapScreen(
    state: LaunchState,
    onRetry: () -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(NibbySpacing.screen), contentAlignment = Alignment.Center) {
        if (state is LaunchState.Retry) {
            NibbyErrorCard(
                stringResource(R.string.groups_error),
                stringResource(state.error.messageRes()),
                stringResource(R.string.retry),
                onRetry,
                Modifier.fillMaxWidth(),
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(NibbySpacing.large),
            ) {
                CircularProgressIndicator()
                Text(stringResource(R.string.session_check))
            }
        }
    }
}

@Composable
internal fun GroupAccessScreen(
    state: LaunchState.Groups,
    onSelect: (GroupId) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onProfile: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(NibbySpacing.screen),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium),
    ) {
        if (state.groups.isEmpty()) {
            Spacer(Modifier.height(102.dp))
            Surface(
                modifier = Modifier.align(Alignment.CenterHorizontally).size(width = 246.dp, height = 210.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.nibby_ic_fridge), null, Modifier.size(88.dp), tint = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(NibbySpacing.section))
            Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.welcome_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(64.dp))
            NibbyButton(stringResource(R.string.create_group), onCreate, Modifier.fillMaxWidth())
            NibbyButton(stringResource(R.string.join_group), onJoin, Modifier.fillMaxWidth(), variant = NibbyButtonVariant.Secondary)
        } else {
            Spacer(Modifier.height(NibbySpacing.large))
            Text(stringResource(R.string.choose_group), style = MaterialTheme.typography.headlineSmall)
            GroupChoices(state, onSelect, onCreate, onJoin)
        }
        NibbyButton(stringResource(R.string.account_profile), onProfile, Modifier.fillMaxWidth(), variant = NibbyButtonVariant.Secondary)
    }
}

@Composable
internal fun GroupChoices(
    state: LaunchState.Groups,
    onSelect: (GroupId) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(NibbySpacing.medium)) {
            if (state.stale) {
                NibbyOfflineBanner(stringResource(R.string.stale), stringResource(R.string.cached_data))
            }
            state.selectionError?.let {
                Text(stringResource(it.messageRes()), color = MaterialTheme.colorScheme.error)
            }
            state.groups.forEach { group ->
                val selected = state.selected?.id == group.id
                ChoiceRow(group.name, if (selected) R.drawable.nibby_ic_check else null, !state.selecting) {
                    onSelect(group.id)
                }
            }
            if (state.selecting) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.CenterHorizontally))
            HorizontalDivider()
            ChoiceRow(stringResource(R.string.create_group), R.drawable.nibby_ic_plus, true, onCreate)
            ChoiceRow(stringResource(R.string.join_group), R.drawable.nibby_ic_users, true, onJoin)
        }
    }
}

@Composable
private fun ChoiceRow(
    text: String,
    icon: Int?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NibbySpacing.minTouchTarget)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = NibbySpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small),
    ) {
        Box(Modifier.size(20.dp)) {
            icon?.let { Icon(painterResource(it), null, tint = MaterialTheme.colorScheme.primary) }
        }
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
