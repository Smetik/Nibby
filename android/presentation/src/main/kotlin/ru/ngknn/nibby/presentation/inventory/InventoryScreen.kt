package ru.ngknn.nibby.presentation.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.components.NibbyErrorCard
import ru.ngknn.nibby.presentation.ui.components.NibbyOfflineBanner
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRow
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRowPlaceholder
import ru.ngknn.nibby.presentation.ui.components.NibbyTextField
import ru.ngknn.nibby.presentation.ui.components.NibbyViewSwitch
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing

/** Показывает одну и ту же выборку партиями в списке и на полках */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InventoryScreen(
    state: InventoryUiState,
    groupName: String,
    onAction: (InventoryAction) -> Unit,
    onChooseGroup: () -> Unit,
    onAdd: () -> Unit,
    onLot: (LotItem) -> Unit,
    groupChoices: (@Composable () -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    val shelvesState = rememberLazyListState()
    val listMode = state.mode == InventoryMode.LIST
    val refreshLabel = stringResource(R.string.inventory_refresh)
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusSearch by remember { mutableStateOf(false) }
    val searchVisible = listMode && (state.content is InventoryContent.Content || state.content == InventoryContent.NoMatches)
    LaunchedEffect(searchVisible, focusSearch) {
        if (searchVisible && focusSearch) {
            focusRequester.requestFocus()
            keyboard?.show()
            focusSearch = false
        }
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing && state.totalCount != null,
        onRefresh = { onAction(InventoryAction.Refresh) },
        modifier =
            Modifier.fillMaxSize().semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction(refreshLabel) {
                            onAction(InventoryAction.Refresh)
                            true
                        },
                    )
            },
    ) {
        val showAdd = !state.stale && state.totalCount?.let { it > 0 } == true && groupChoices == null
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = if (listMode) listState else shelvesState,
            contentPadding =
                PaddingValues(
                    start = NibbySpacing.screen,
                    end = NibbySpacing.screen,
                    top = NibbySpacing.small,
                    bottom = if (showAdd) 88.dp else NibbySpacing.large,
                ),
            verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium),
        ) {
            item("header") {
                InventoryHeader(groupName, state.totalCount, onChooseGroup)
            }
            groupChoices?.let { choices -> item("groups") { choices() } }

            if (state.content !is InventoryContent.Error) {
                item("mode") {
                    NibbyViewSwitch(state.mode.ordinal, { onAction(InventoryAction.ChangeMode(InventoryMode.entries[it])) })
                }
            }

            if (state.stale) {
                item("stale") {
                    val title = if (state.problem == DomainError.Offline) R.string.offline else R.string.stale
                    NibbyOfflineBanner(
                        stringResource(title),
                        stringResource(R.string.cached_data),
                        onRetry = if (state.refreshing) null else ({ onAction(InventoryAction.Retry) }),
                    )
                }
            }

            inventoryItems(state, focusRequester, onAction, onAdd, onLot) {
                focusSearch = true
                onAction(InventoryAction.ChangeMode(InventoryMode.LIST))
            }
        }
        if (showAdd) {
            FloatingActionButton(
                onClick = onAdd,
                modifier = Modifier.align(Alignment.BottomEnd).padding(NibbySpacing.screen),
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(painterResource(R.drawable.nibby_ic_plus), stringResource(R.string.add_product))
            }
        }
    }
}

private fun LazyListScope.inventoryItems(
    state: InventoryUiState,
    focusRequester: FocusRequester,
    onAction: (InventoryAction) -> Unit,
    onAdd: () -> Unit,
    onLot: (LotItem) -> Unit,
    onShelfSearch: () -> Unit,
) {
    when (val content = state.content) {
        is InventoryContent.Error -> {
            item("error") {
                NibbyErrorCard(
                    stringResource(R.string.inventory_error),
                    stringResource(content.problem.messageRes()),
                    stringResource(R.string.retry),
                    { onAction(InventoryAction.Retry) },
                    Modifier.fillMaxWidth().padding(top = 80.dp),
                )
            }
        }

        InventoryContent.Loading -> {
            items(5, key = { "loading-$it" }) {
                Column(verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium)) {
                    NibbyProductRowPlaceholder(Modifier.padding(top = NibbySpacing.small))
                    HorizontalDivider()
                }
            }
            item("loading-text") {
                Text(
                    stringResource(R.string.inventory_loading),
                    Modifier.fillMaxWidth().padding(NibbySpacing.large),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        InventoryContent.NoStock -> {
            item("empty") { EmptyStock(addEnabled = !state.stale, onAdd = onAdd) }
        }

        InventoryContent.NoMatches, is InventoryContent.Content -> {
            item("filters") {
                InventoryFilters(
                    state,
                    onAction,
                    focusRequester,
                    onShelfSearch = onShelfSearch,
                )
            }
            if (content is InventoryContent.Content) {
                if (state.mode == InventoryMode.LIST) {
                    items(content.items, key = { it.id.value.toString() }) { item ->
                        val picture = productPicture(item.name)
                        NibbyProductRow(
                            title = item.name,
                            remainingText = stringResource(R.string.lot_remaining, item.quantityText(), item.accountingText()),
                            isPersonal = item.isPersonal,
                            isLowStock = false,
                            image = painterResource(picture),
                            onClick = { onLot(item) },
                            modifier = Modifier.fillMaxWidth(),
                            imageColorFilter =
                                if (picture == R.drawable.nibby_ic_package) {
                                    ColorFilter.tint(MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                        )
                    }
                } else {
                    val shelves = content.items.chunked(3)
                    items(shelves, key = { shelf -> "shelf-${shelf.first().id.value}" }) { shelf ->
                        Shelf(shelf, onLot)
                    }
                }
            } else {
                item("no-matches") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = NibbySpacing.section),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(NibbySpacing.large),
                    ) {
                        Text(stringResource(R.string.inventory_no_matches), style = MaterialTheme.typography.titleLarge)
                        NibbyButton(
                            stringResource(R.string.inventory_clear_filters),
                            { onAction(InventoryAction.ClearFilters) },
                            variant = NibbyButtonVariant.Secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun InventoryHeader(
    groupName: String,
    totalCount: Int?,
    onChooseGroup: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = NibbySpacing.minTouchTarget)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.choose_group), onClick = onChooseGroup),
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall),
    ) {
        Text(
            stringResource(R.string.my_group),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
            Text(groupName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineSmall)
            Icon(painterResource(R.drawable.nibby_ic_chevron_down), null, Modifier.size(20.dp))
        }
        if (totalCount != null) {
            Text(
                pluralStringResource(R.plurals.inventory_products, totalCount, totalCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InventoryFilters(
    state: InventoryUiState,
    onAction: (InventoryAction) -> Unit,
    focusRequester: FocusRequester,
    onShelfSearch: () -> Unit,
) {
    Column {
        if (state.mode == InventoryMode.LIST) {
            val label = stringResource(R.string.inventory_search)
            NibbyTextField(
                value = state.query,
                onValueChange = { onAction(InventoryAction.ChangeQuery(it)) },
                label = label,
                modifier = Modifier.fillMaxWidth(),
                placeholder = label,
                compact = true,
                focusRequester = focusRequester,
                leadingIcon = { Icon(painterResource(R.drawable.nibby_ic_search), null) },
            )
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.inventory_shelves_title), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                IconButton(onClick = onShelfSearch) {
                    Icon(painterResource(R.drawable.nibby_ic_search), stringResource(R.string.inventory_search))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
            InventoryFilter.entries.forEach { filter ->
                val label =
                    when (filter) {
                        InventoryFilter.ALL -> R.string.inventory_filter_all
                        InventoryFilter.SHARED -> R.string.inventory_filter_shared
                        InventoryFilter.PERSONAL -> R.string.inventory_filter_personal
                    }
                FilterChip(
                    selected = state.filter == filter,
                    onClick = { onAction(InventoryAction.ChangeFilter(filter)) },
                    label = { Text(stringResource(label)) },
                    shape = CircleShape,
                    colors =
                        FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                )
            }
        }
    }
}

@Composable
private fun EmptyStock(
    addEnabled: Boolean,
    onAdd: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NibbySpacing.extraLarge),
    ) {
        Icon(
            painterResource(R.drawable.nibby_ic_fridge),
            null,
            Modifier.size(84.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(stringResource(R.string.inventory_empty), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.inventory_empty_message),
            Modifier.padding(horizontal = NibbySpacing.extraLarge),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (addEnabled) {
            Spacer(Modifier.height(NibbySpacing.extraLarge))
            NibbyButton(stringResource(R.string.add_product), onAdd, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Shelf(
    items: List<LotItem>,
    onLot: (LotItem) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.primaryContainer,
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Column(
            Modifier
                .padding(NibbySpacing.small)
                .background(colors.background, MaterialTheme.shapes.large)
                .padding(NibbySpacing.small),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall)) {
                items.forEach { item ->
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = NibbySpacing.minTouchTarget)
                            .clickable(role = Role.Button) { onLot(item) }
                            .padding(vertical = NibbySpacing.large),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(NibbySpacing.extraSmall),
                    ) {
                        ProductPicture(item.name, Modifier.size(48.dp))
                        Text(item.name, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        Text(item.quantityText(), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                        Text(item.accountingText(), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                    }
                }
                repeat(3 - items.size) { Spacer(Modifier.weight(1f)) }
            }
            HorizontalDivider(thickness = 4.dp, color = colors.outline)
        }
    }
}

@Composable
internal fun LotItem.quantityText(): String {
    val unitRes =
        when (unit) {
            ProductUnit.G -> R.string.unit_g
            ProductUnit.ML -> R.string.unit_ml
            ProductUnit.PCS -> R.string.unit_pcs
        }
    return stringResource(unitRes, remaining)
}

@Composable
internal fun LotItem.accountingText(): String =
    stringResource(
        when (accounting) {
            LotAccounting.PERSONAL -> R.string.lot_accounting_personal
            LotAccounting.EQUAL -> R.string.lot_accounting_equal
            LotAccounting.BY_CONSUMPTION -> R.string.lot_accounting_consumption
            LotAccounting.GROUP -> R.string.lot_accounting_group
        },
    )
