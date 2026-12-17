package ru.ngknn.nibby.presentation.stock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.ConsumptionQuote
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.validation.InputValidation
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.flow.Choices
import ru.ngknn.nibby.presentation.flow.DestructiveOption
import ru.ngknn.nibby.presentation.flow.DetailLine
import ru.ngknn.nibby.presentation.flow.Field
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.ReadPane
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.displayDate
import ru.ngknn.nibby.presentation.flow.labelRes
import ru.ngknn.nibby.presentation.flow.memberLabel
import ru.ngknn.nibby.presentation.flow.rubles
import ru.ngknn.nibby.presentation.inventory.ProductPicture
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.problemOrNull
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import kotlin.math.abs

/** Показывает черновик покупки и подтвержденный состав группы */
@Composable
internal fun NewPurchaseScreen(
    onBack: () -> Unit,
    model: NewPurchaseViewModel = hiltViewModel(),
) {
    val draft by model.draft.collectAsStateWithLifecycle()
    val errors by model.errors.collectAsStateWithLifecycle()
    val user by model.user.collectAsStateWithLifecycle()
    val action by model.actionState.collectAsStateWithLifecycle()
    val enabled = !action.locked
    FlowPage(stringResource(R.string.purchase_new), onBack, model) {
        Field(
            stringResource(R.string.purchase_name),
            draft.name,
            { v -> model.edit { it.copy(name = v) } },
            errors["name"]?.let { stringResource(it) },
            enabled = enabled,
        )
        Field(
            stringResource(R.string.barcode_label),
            draft.barcode,
            { v -> model.edit { it.copy(barcode = v) } },
            errors["barcode"]?.let { stringResource(it) },
            KeyboardType.Number,
            enabled = enabled,
        )
        Choices(stringResource(R.string.purchase_unit), ProductUnit.entries, draft.unit, { stringResource(it.labelRes()) }, enabled) { v ->
            model.edit {
                it.copy(unit = v)
            }
        }
        errors["unit"]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Field(stringResource(R.string.purchase_qty), draft.quantity, { v ->
            model.edit {
                it.copy(quantity = v)
            }
        }, errors["quantity"]?.let { stringResource(it) }, KeyboardType.Number, enabled = enabled)
        Field(stringResource(R.string.purchase_cost), draft.price, { v ->
            model.edit {
                it.copy(price = v)
            }
        }, errors["price"]?.let { stringResource(it) }, KeyboardType.Decimal, enabled = enabled)
        PurchaseDateField(draft.date, enabled) { date -> model.edit { it.copy(date = date) } }
        val idle = ActionFeedback(model, onBack)
        ReadPane(model.members, model::refresh) { members, current ->
            val payer = members.find { it.userId == (draft.payer ?: user?.id) }
            Choices(stringResource(R.string.purchase_payer), members, payer, { memberLabel(it.userId, user?.id, members) }, enabled) { m ->
                model.edit {
                    it.copy(payer = m.userId)
                }
            }
            errors["payer"]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            SplitFields(draft.mode, draft.participants, members, user?.id, enabled, { mode -> model.edit { it.copy(mode = mode) } }) { id ->
                model.edit { it.copy(participants = it.participants.toggle(id)) }
            }
            errors["mode"]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Submit(stringResource(R.string.purchase_save), idle && current && members.isNotEmpty(), model::save)
        }
    }
}

/** Показывает сведения о партии и доступные для нее действия */
@Composable
internal fun PurchaseDetailsScreen(
    onBack: () -> Unit,
    model: PurchaseDetailsViewModel = hiltViewModel(),
) {
    val user by model.user.collectAsStateWithLifecycle()
    val memberState by model.members.collectAsStateWithLifecycle()
    val members = (memberState as? ReadState.Data)?.snapshot?.value.orEmpty()
    val action by model.actionState.collectAsStateWithLifecycle()
    var editor by rememberSaveable { mutableStateOf<LotEditor?>(null) }
    var consumedEntry by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(action) {
        if (action is ActionState.RecoveryRequired || action == ActionState.Reviewed) editor = null
    }
    FlowPage(stringResource(R.string.purchase_details), onBack, model) {
        val idle =
            ActionFeedback(
                model,
                onDone = {
                    val deleted = editor == LotEditor.DELETE
                    editor = null
                    if (deleted) onBack()
                },
                showStatus = editor == null,
            )
        ReadPane(model.lot, model::refresh) { lot, current ->
            val period = lot.currentPeriod
            if (period == null) {
                Text(stringResource(R.string.purchase_removed))
            } else {
                val owner = period.ownership as? Ownership.User
                val canUse = current && period.canConsume(user?.id)
                val payer = user?.id == lot.payerUserId
                val transferred = owner != null && owner.userId != lot.payerUserId
                val author = user?.id == lot.authorUserId
                val remaining = period.remainingQuantity.value
                LaunchedEffect(canUse) {
                    if (canUse && idle && model.openConsumption && !consumedEntry) {
                        editor = LotEditor.USE
                        consumedEntry = true
                    }
                }
                LotSummary(lot, period, user?.id, members)
                if (idle && current) {
                    if (canUse) Submit(stringResource(R.string.purchase_use)) { editor = LotEditor.USE }
                    if (payer && !transferred) {
                        Option(stringResource(R.string.purchase_edit)) { editor = LotEditor.METADATA }
                        if (remaining ==
                            lot.initialQuantity.value
                        ) {
                            Option(stringResource(R.string.purchase_edit_terms)) { editor = LotEditor.TERMS }
                        }
                    }
                    if (((payer && !transferred) || owner?.userId == user?.id) &&
                        remaining > 0
                    ) {
                        DestructiveOption(stringResource(R.string.purchase_discard)) { editor = LotEditor.DISCARD }
                    }
                    if (!transferred && (payer || author) &&
                        remaining == lot.initialQuantity.value
                    ) {
                        DestructiveOption(stringResource(R.string.purchase_remove)) { editor = LotEditor.DELETE }
                    }
                    if (owner != null && owner.userId != user?.id && user != null && remaining > 0) {
                        Option(stringResource(R.string.purchase_request_buyout)) { editor = LotEditor.BUYOUT }
                    }
                }
                val editing = editor
                if (editing != null && (current || action.locked)) {
                    PurchaseEditorSheet(editing, lot, remaining, members, idle, current, model) {
                        if (model.canEdit) {
                            model.clearResult()
                            editor = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LotSummary(
    lot: PurchaseLot,
    period: AccountingPeriod,
    user: UserId?,
    members: List<Membership>,
) {
    val owner = period.ownership as? Ownership.User
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        ProductPicture(lot.name, Modifier.size(96.dp))
    }
    Text(lot.name, style = MaterialTheme.typography.headlineSmall)
    Text(
        stringResource(R.string.purchase_remaining, period.remainingQuantity.value, stringResource(lot.unit.labelRes())),
        color = MaterialTheme.colorScheme.primary,
    )
    HorizontalDivider()
    DetailLine(stringResource(R.string.purchase_payer), memberLabel(lot.payerUserId, user, members))
    if (owner?.userId != lot.payerUserId) {
        DetailLine(
            stringResource(R.string.purchase_owner_label),
            owner?.let { memberLabel(it.userId, user, members) } ?: stringResource(R.string.group),
        )
    }
    DetailLine(
        stringResource(R.string.purchase_split),
        owner?.let { stringResource(it.mode.labelRes()) } ?: stringResource(R.string.purchase_group_stock),
    )
    DetailLine(stringResource(R.string.purchase_date_label), lot.purchaseDate.displayDate())
    DetailLine(stringResource(R.string.purchase_cost_label), lot.initialCost.rubles())
    lot.barcode?.let { DetailLine(stringResource(R.string.barcode_label), it.value) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseEditorSheet(
    editing: LotEditor,
    lot: PurchaseLot,
    remaining: Long,
    members: List<Membership>,
    idle: Boolean,
    current: Boolean,
    model: PurchaseDetailsViewModel,
    onDismiss: () -> Unit,
) {
    key(editing) {
        val allowDismiss by rememberUpdatedState(idle)
        val sheet = rememberModalBottomSheetState(confirmValueChange = { it != SheetValue.Hidden || allowDismiss })
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheet,
            sheetGesturesEnabled = idle,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(NibbySpacing.screen),
                verticalArrangement = Arrangement.spacedBy(NibbySpacing.medium),
            ) {
                Text(stringResource(editing.title), style = MaterialTheme.typography.titleLarge)
                Text("${lot.name} · $remaining ${stringResource(lot.unit.labelRes())}")
                val formIdle = ActionFeedback(model, consumeSuccess = false)
                LotFields(editing, lot, members, formIdle && current, model)
                if (idle) Option(stringResource(R.string.flow_close), onDismiss)
            }
        }
    }
}

@Composable
private fun LotFields(
    editor: LotEditor,
    lot: PurchaseLot,
    members: List<Membership>,
    enabled: Boolean,
    model: PurchaseDetailsViewModel,
) {
    val account by model.user.collectAsStateWithLifecycle()
    val period = requireNotNull(lot.currentPeriod)
    val owner = period.ownership as? Ownership.User
    val remaining = period.remainingQuantity.value
    var raw by remember {
        mutableStateOf(
            if (editor ==
                LotEditor.DISCARD
            ) {
                remaining.toString()
            } else if (editor == LotEditor.TERMS) {
                lot.initialQuantity.value.toString()
            } else {
                "1"
            },
        )
    }
    var price by remember {
        mutableStateOf(
            if (editor ==
                LotEditor.TERMS
            ) {
                java.math.BigDecimal
                    .valueOf(lot.initialCost.value, 2)
                    .toPlainString()
            } else {
                ""
            },
        )
    }
    var mode by remember { mutableStateOf(if (editor == LotEditor.BUYOUT) SplitMode.PERSONAL else owner?.mode) }
    var participants by remember {
        mutableStateOf(
            owner
                ?.shares
                ?.map { it.userId }
                ?.toSet()
                .orEmpty(),
        )
    }
    var name by remember { mutableStateOf(lot.name) }
    var date by remember { mutableStateOf(lot.purchaseDate.toString()) }
    var barcode by remember { mutableStateOf(lot.barcode?.value.orEmpty()) }
    val quantity = (InputValidation.parseQuantity(raw) as? Outcome.Success)?.value
    val amount = (InputValidation.parseRubles(price) as? Outcome.Success)?.value
    val split =
        when (mode) {
            SplitMode.PERSONAL -> SplitSelection.Personal
            SplitMode.BY_CONSUMPTION -> SplitSelection.ByConsumption
            SplitMode.EQUAL -> participants.takeIf { it.isNotEmpty() }?.let { SplitSelection.Equal.create(it.toList()) }
            null -> null
        }
    when (editor) {
        LotEditor.USE, LotEditor.DISCARD -> {
            val valid = quantity?.value?.let { it in 1..remaining } == true
            if (lot.unit == ProductUnit.PCS) {
                Row(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.medium)) {
                    TextButton(
                        onClick = { raw = (quantity!!.value - 1).toString() },
                        enabled = enabled && (quantity?.value ?: 0) > 1,
                    ) { Text("−") }
                    Text(raw, style = MaterialTheme.typography.titleLarge)
                    TextButton(
                        onClick = { raw = ((quantity?.value ?: 0) + 1).toString() },
                        enabled = enabled && (quantity?.value ?: 0) < remaining,
                    ) { Text("+") }
                }
            } else {
                Field(
                    stringResource(R.string.purchase_qty_unit, stringResource(lot.unit.labelRes())),
                    raw,
                    { raw = it },
                    if (valid) null else stringResource(R.string.purchase_qty_bounds, remaining),
                    KeyboardType.Number,
                    enabled = enabled,
                )
            }
            if (valid) Text(stringResource(R.string.purchase_after_usage, remaining - quantity.value, stringResource(lot.unit.labelRes())))
            if (editor == LotEditor.DISCARD) Text(stringResource(R.string.purchase_discard_rules))
            val needsQuote = editor == LotEditor.USE && owner?.mode == SplitMode.BY_CONSUMPTION
            var request by remember { mutableStateOf(0) }
            val estimate =
                if (needsQuote && valid && enabled) {
                    key(lot.version, period.id, quantity, account?.id, request) {
                        produceState<Outcome<ConsumptionQuote>?>(null) {
                            delay(300)
                            value = model.quote(lot, requireNotNull(quantity))
                        }.value
                    }
                } else {
                    null
                }
            val quote = (estimate as? Outcome.Success)?.value
            if (needsQuote && valid && enabled) {
                if (quote != null) {
                    Text(stringResource(R.string.consumption_estimate_cost, quote.cost.rubles()))
                    Text(
                        stringResource(
                            R.string.consumption_estimate_balance,
                            balanceLabel(quote.balanceBefore),
                            balanceLabel(quote.balanceAfter),
                        ),
                    )
                } else {
                    val error = estimate?.problemOrNull()
                    if (error == null) {
                        Text(stringResource(R.string.consumption_estimate_loading))
                    } else {
                        Text(stringResource(error.messageRes()), color = MaterialTheme.colorScheme.error)
                        Option(stringResource(R.string.retry)) { request++ }
                    }
                }
            }
            Submit(stringResource(editor.title), enabled && valid && (!needsQuote || quote != null)) {
                model.consume(lot, raw, editor == LotEditor.DISCARD, quote)
            }
        }

        LotEditor.METADATA -> {
            val purchaseDate = (InputValidation.parsePurchaseDate(date) as? Outcome.Success)?.value
            val code = (InputValidation.parseBarcode(barcode) as? Outcome.Success)?.value
            val valid = name.isNotBlank() && purchaseDate != null && (barcode.isBlank() || code != null)
            Field(stringResource(R.string.purchase_name), name, { name = it }, enabled = enabled)
            Field(stringResource(R.string.barcode_label), barcode, { barcode = it }, keyboard = KeyboardType.Number, enabled = enabled)
            PurchaseDateField(date, enabled) { date = it }
            Submit(stringResource(R.string.flow_save), enabled && valid) {
                model.update(lot, PurchaseChange.Metadata(name, BarcodeChange.Set(code), purchaseDate))
            }
        }

        LotEditor.TERMS, LotEditor.BUYOUT -> {
            if (editor ==
                LotEditor.TERMS
            ) {
                Field(stringResource(R.string.purchase_qty), raw, { raw = it }, keyboard = KeyboardType.Number, enabled = enabled)
            }
            Field(
                if (editor ==
                    LotEditor.BUYOUT
                ) {
                    stringResource(R.string.purchase_buyout_cost)
                } else {
                    stringResource(R.string.purchase_cost)
                },
                price,
                { price = it },
                keyboard = KeyboardType.Decimal,
                enabled = enabled,
            )
            SplitFields(mode, participants, members, account?.id, enabled, { mode = it }) { participants = participants.toggle(it) }
            if (editor == LotEditor.BUYOUT) {
                Text(stringResource(R.string.purchase_buyout_rules))
                Submit(
                    stringResource(R.string.buyout_send),
                    enabled && amount != null && split != null,
                ) { model.propose(lot, price, requireNotNull(split)) }
            } else {
                Submit(stringResource(R.string.flow_save), enabled && (quantity?.value ?: 0) > 0 && amount != null && split != null) {
                    model.update(lot, PurchaseChange.Financial(requireNotNull(quantity), requireNotNull(amount), requireNotNull(split)))
                }
            }
        }

        LotEditor.DELETE -> {
            Text(stringResource(R.string.purchase_removal_rules))
            DestructiveOption(stringResource(R.string.purchase_remove), enabled) { model.delete(lot) }
        }
    }
}

private enum class LotEditor(
    val title: Int,
) {
    USE(R.string.purchase_use_full),
    DISCARD(R.string.purchase_discard),
    METADATA(R.string.purchase_edit_product),
    TERMS(R.string.purchase_edit_terms),
    DELETE(R.string.purchase_remove),
    BUYOUT(R.string.purchase_request_buyout),
}

@Composable
private fun SplitFields(
    mode: SplitMode?,
    participants: Set<UserId>,
    members: List<Membership>,
    user: UserId?,
    enabled: Boolean,
    onMode: (SplitMode) -> Unit,
    toggle: (UserId) -> Unit,
) {
    Text(stringResource(R.string.purchase_access), style = MaterialTheme.typography.labelMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
        FilterChip(
            selected = mode == SplitMode.PERSONAL,
            onClick = { onMode(SplitMode.PERSONAL) },
            enabled = enabled,
            label = { Text(stringResource(R.string.split_personal)) },
        )
        FilterChip(
            selected = mode != null && mode != SplitMode.PERSONAL,
            onClick = { onMode(SplitMode.BY_CONSUMPTION) },
            enabled = enabled,
            label = { Text(stringResource(R.string.inventory_filter_shared)) },
        )
    }
    if (mode != null && mode != SplitMode.PERSONAL) {
        Text(stringResource(R.string.purchase_split), style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
            listOf(SplitMode.EQUAL, SplitMode.BY_CONSUMPTION).forEach { option ->
                FilterChip(
                    selected = mode == option,
                    onClick = { onMode(option) },
                    enabled = enabled,
                    label = { Text(stringResource(option.labelRes())) },
                )
            }
        }
    }
    if (mode == SplitMode.EQUAL) {
        Text(stringResource(R.string.purchase_participants), style = MaterialTheme.typography.titleSmall)
        members.forEach { member ->
            Row {
                Checkbox(checked = member.userId in participants, onCheckedChange = { toggle(member.userId) }, enabled = enabled)
                Text(memberLabel(member.userId, user, members), Modifier.padding(top = NibbySpacing.medium))
            }
        }
    }
}

private fun SplitMode.labelRes(): Int =
    when (this) {
        SplitMode.PERSONAL -> R.string.split_personal
        SplitMode.EQUAL -> R.string.lot_accounting_equal
        SplitMode.BY_CONSUMPTION -> R.string.split_by_consumption
    }

private fun <T> Set<T>.toggle(item: T) = if (item in this) this - item else this + item

@Composable
private fun balanceLabel(balance: Long): String =
    when {
        balance > 0 -> stringResource(R.string.debt_outgoing_amount, MoneyMinor(balance).rubles())
        balance < 0 -> stringResource(R.string.debt_incoming_amount, MoneyMinor(abs(balance)).rubles())
        else -> stringResource(R.string.consumption_estimate_no_debt)
    }
