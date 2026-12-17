package ru.ngknn.nibby.presentation.inventory

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.launch.GroupChoices
import ru.ngknn.nibby.presentation.launch.LaunchState
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

/** Связывает состояние холодильника с локальными панелями и переходами */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InventoryRoute(
    group: LaunchState.Groups,
    viewModel: InventoryViewModel,
    onSelectGroup: (GroupId) -> Unit,
    onAccessLost: (GroupId) -> Unit,
    onCreateGroup: () -> Unit,
    onJoinGroup: () -> Unit,
    onScan: () -> Unit,
    onAddManually: () -> Unit,
    onDetails: (LotId, Boolean) -> Unit,
) {
    val selected = group.selected ?: return
    val state by viewModel.state.collectAsStateWithLifecycle()
    val failure = (state.content as? InventoryContent.Error)?.problem
    LaunchedEffect(failure) {
        if (failure is DomainError.Forbidden || failure is DomainError.NotFound) onAccessLost(selected.id)
    }
    var pickingGroup by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var pickedLotId by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = pickingGroup) { pickingGroup = false }

    val choices: (@Composable () -> Unit)? =
        if (pickingGroup) {
            {
                GroupChoices(group, { id ->
                    if (id == selected.id) pickingGroup = false else onSelectGroup(id)
                }, {
                    pickingGroup = false
                    onCreateGroup()
                }, {
                    pickingGroup = false
                    onJoinGroup()
                })
            }
        } else {
            null
        }
    InventoryScreen(
        state,
        selected.name,
        viewModel::onAction,
        onChooseGroup = { pickingGroup = !pickingGroup },
        onAdd = { adding = true },
        onLot = { pickedLotId = it.id.value.toString() },
        groupChoices = choices,
    )
    if (adding && !state.stale && state.totalCount != null) {
        ModalBottomSheet(onDismissRequest = { adding = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(NibbySpacing.screen),
                verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium),
            ) {
                Text(stringResource(R.string.add_product), style = MaterialTheme.typography.titleLarge)
                AddOption(R.string.scan_barcode, R.string.scan_barcode_hint) {
                    adding = false
                    onScan()
                }
                AddOption(R.string.add_manually, R.string.add_manually_hint) {
                    adding = false
                    onAddManually()
                }
            }
        }
    }

    val lot = (state.content as? InventoryContent.Content)?.items?.find { it.id.value.toString() == pickedLotId }
    if (lot != null) {
        ModalBottomSheet(onDismissRequest = { pickedLotId = null }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(NibbySpacing.screen),
                verticalArrangement = Arrangement.spacedBy(NibbySpacing.large),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NibbySpacing.large)) {
                    ProductPicture(lot.name, Modifier.size(56.dp))
                    Column {
                        Text(lot.name, style = MaterialTheme.typography.titleLarge)
                        Text(lot.quantityText(), color = MaterialTheme.colorScheme.primary)
                    }
                }
                HorizontalDivider()
                Text(lot.accountingText(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!state.stale && !lot.isPersonal) {
                    NibbyButton(stringResource(R.string.purchase_use), {
                        pickedLotId = null
                        onDetails(lot.id, true)
                    }, Modifier.fillMaxWidth())
                }
                NibbyButton(stringResource(R.string.lot_details), {
                    pickedLotId = null
                    onDetails(lot.id, false)
                }, Modifier.fillMaxWidth(), variant = NibbyButtonVariant.Secondary)
            }
        }
    }
}

@Composable
private fun AddOption(
    title: Int,
    hint: Int,
    onClick: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = NibbySpacing.minTouchTarget)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(NibbySpacing.large),
        ) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall)
        }
    }
}
