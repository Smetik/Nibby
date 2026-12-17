package ru.ngknn.nibby.presentation.finance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ConfirmAction
import ru.ngknn.nibby.presentation.flow.DetailLine
import ru.ngknn.nibby.presentation.flow.Field
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.ReadPane
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.SummaryCard
import ru.ngknn.nibby.presentation.flow.SummaryRow
import ru.ngknn.nibby.presentation.flow.displayDate
import ru.ngknn.nibby.presentation.flow.labelRes
import ru.ngknn.nibby.presentation.flow.memberLabel
import ru.ngknn.nibby.presentation.flow.rubles
import ru.ngknn.nibby.presentation.flow.userDate
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import java.time.ZoneId

@Composable
internal fun DebtsScreen(
    model: FinanceViewModel,
    onDetails: (UserId) -> Unit,
    onRequests: () -> Unit,
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    FlowPage(
        stringResource(R.string.debts),
        titleAction = { TextButton(onClick = onRequests) { Text(stringResource(R.string.debt_requests)) } },
    ) {
        ReadPane(model.debts, model::refresh) { pairs, _ ->
            val account = me?.id
            val outgoing = pairs.filter { account != null && it.debtorUserId == account }
            val incoming = pairs.filter { account != null && it.creditorUserId == account }
            if (account != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
                    DebtTotal(R.string.debt_outgoing, outgoing, Modifier.weight(1f))
                    DebtTotal(R.string.debt_incoming, incoming, Modifier.weight(1f))
                }
            }
            if (outgoing.isEmpty() && incoming.isEmpty()) Text(stringResource(R.string.debt_no_debts))
            if (outgoing.isNotEmpty()) Text(stringResource(R.string.debt_outgoing), style = MaterialTheme.typography.titleLarge)
            outgoing.forEach { pair ->
                val other = requireNotNull(pair.creditorUserId)
                SummaryRow(
                    title = memberLabel(other, account, members),
                    leading = { Icon(painterResource(R.drawable.nibby_ic_user), null) },
                    trailing = { Text(pair.amount.rubles(), style = MaterialTheme.typography.titleSmall) },
                ) { onDetails(other) }
            }
            if (incoming.isNotEmpty()) Text(stringResource(R.string.debt_incoming), style = MaterialTheme.typography.titleLarge)
            incoming.forEach { pair ->
                val other = requireNotNull(pair.debtorUserId)
                SummaryRow(
                    title = memberLabel(other, account, members),
                    leading = { Icon(painterResource(R.drawable.nibby_ic_user), null) },
                    trailing = { Text(pair.amount.rubles(), style = MaterialTheme.typography.titleSmall) },
                ) { onDetails(other) }
            }
        }
    }
}

@Composable
private fun DebtTotal(
    title: Int,
    pairs: List<DebtPair>,
    modifier: Modifier,
) {
    val total = pairs.sumOf { it.amount.value.toBigInteger() }
    SummaryCard(modifier) {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
        Text(total.rubles(), style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun DebtDetailsScreen(
    other: UserId,
    onBack: () -> Unit,
    model: FinanceViewModel = hiltViewModel(),
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    var page by remember { mutableStateOf(0) }
    var visited by remember { mutableStateOf(emptyList<Int>()) }
    val read = remember(other, page) { model.details(other, PageRequest(30, page)) }
    var dialog by remember { mutableStateOf<DebtIntent?>(null) }
    FlowPage(stringResource(R.string.debt_details), onBack, model) {
        val idle = ActionFeedback(model, verify = { model.verifyDebt(other, PageRequest(30, page)) })
        ReadPane(read, model::refresh) { details, current ->
            val pair = details.balance
            val amount = pair.amount
            val creditor = me?.id != null && pair.creditorUserId == me?.id
            val debtor = me?.id != null && pair.debtorUserId == me?.id
            val otherName = memberLabel(other, me?.id, members)
            SummaryCard {
                Text(otherName)
                Text(
                    if (amount.value ==
                        0L
                    ) {
                        stringResource(R.string.debt_settled)
                    } else if (creditor) {
                        stringResource(R.string.debt_incoming_amount, amount.rubles())
                    } else {
                        stringResource(R.string.debt_outgoing_amount, amount.rubles())
                    },
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Text(stringResource(R.string.debt_charges), style = MaterialTheme.typography.titleMedium)
            if (details.charges.items.isEmpty()) Text(stringResource(R.string.debt_no_charges))
            details.charges.items.forEach { charge ->
                SummaryCard {
                    Text(charge.source.name, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.debt_charge_purchase, charge.source.purchaseDate.displayDate()))
                    Text(
                        stringResource(
                            R.string.debt_charge_summary,
                            charge.charge.createdAt
                                .userDate(ZoneId.systemDefault())
                                .displayDate(),
                            charge.charge.amount.rubles(),
                            charge.charge.outstanding.rubles(),
                        ),
                    )
                    if (charge.charge.voided) Text(stringResource(R.string.debt_charge_canceled))
                    if (charge.charge.settled.value > 0) Text(stringResource(R.string.debt_charge_settled, charge.charge.settled.rubles()))
                    if (charge.charge.offset.value > 0) Text(stringResource(R.string.debt_charge_offset, charge.charge.offset.rubles()))
                    charge.settlements.forEach { settlement ->
                        Text("${stringResource(settlement.operation.kind.labelRes())} · ${settlement.allocation.amount.rubles()}")
                    }
                    charge.offsets.forEach { offset ->
                        Text(stringResource(R.string.debt_charge_counter, offset.counterSource.name, offset.offset.amount.rubles()))
                    }
                }
            }
            if (idle && visited.isNotEmpty()) {
                Option(stringResource(R.string.debt_previous)) {
                    page = visited.last()
                    visited = visited.dropLast(1)
                }
            }
            details.charges.nextOffset?.takeIf { idle }?.let { next ->
                Option(stringResource(R.string.debt_next)) {
                    visited = visited + page
                    page = next
                }
            }
            if (idle && current && amount.value > 0) {
                if (debtor) {
                    Submit(stringResource(R.string.debt_record_payment)) { dialog = DebtIntent.RecordRepayment }
                    Option(stringResource(R.string.debt_ask_forgiveness)) { dialog = DebtIntent.RequestForgiveness }
                }
                if (creditor) Submit(stringResource(R.string.debt_forgive)) { dialog = DebtIntent.Forgive }
            }
            dialog?.let { intent ->
                AmountDialog(stringResource(intent.labelRes()), amount, onClose = { dialog = null }) {
                    dialog = null
                    if (current && idle) model.send(pair, it, intent, otherName)
                }
            }
        }
    }
}

@Composable
private fun AmountDialog(
    title: String,
    max: MoneyMinor,
    onClose: () -> Unit,
    onSubmit: (MoneyMinor) -> Unit,
) {
    var raw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    ConfirmAction(title, onClose, {
        val amount = debtAmount(raw, max)
        if (amount == null) error = true else onSubmit(amount)
    }) {
        Field(stringResource(R.string.debt_amount), raw, {
            raw = it
            error = false
        }, if (error) stringResource(R.string.debt_amount_error, max.rubles()) else null, KeyboardType.Decimal)
    }
}

@Composable
internal fun DebtRequestsScreen(
    onBack: () -> Unit,
    onOpen: (DebtOperationId) -> Unit,
    model: FinanceViewModel = hiltViewModel(),
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    FlowPage(stringResource(R.string.debt_requests), onBack) {
        ReadPane(model.requests, model::refresh) { requests, _ ->
            val own = me?.id
            val related = requests.filter { it.debtorUserId == own || it.creditorUserId == own }
            if (related.isEmpty()) Text(stringResource(R.string.debt_no_requests))
            listOf(false, true).forEach { outgoing ->
                val rows = related.filter { (it.initiatorUserId == own) == outgoing }
                if (rows.isNotEmpty()) {
                    Text(
                        if (outgoing) stringResource(R.string.debt_request_outgoing) else stringResource(R.string.debt_request_incoming),
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                rows.forEach { row ->
                    val other = if (row.debtorUserId == own) row.creditorUserId else row.debtorUserId
                    Option(
                        "${memberLabel(
                            other,
                            own,
                            members,
                        )} · ${stringResource(row.kind.labelRes())} · ${row.amount.rubles()} · ${stringResource(row.state.labelRes())}",
                    ) { onOpen(row.id) }
                }
            }
        }
    }
}

@Composable
internal fun DebtRequestScreen(
    id: DebtOperationId,
    onBack: () -> Unit,
    model: FinanceViewModel = hiltViewModel(),
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val data = remember(id) { model.request(id) }
    var decision by remember { mutableStateOf<RequestDecision?>(null) }
    FlowPage(stringResource(R.string.debt_request), onBack, model) {
        val idle = ActionFeedback(model, verify = { model.verifyRequest(id) })
        ReadPane(data, model::refresh) { result, current ->
            val operation = result.operation
            val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
            SummaryCard {
                Text(stringResource(operation.kind.labelRes()), style = MaterialTheme.typography.titleLarge)
                Text(operation.amount.rubles(), style = MaterialTheme.typography.headlineSmall)
                DetailLine(stringResource(R.string.debt_from), memberLabel(operation.debtorUserId, me?.id, members))
                DetailLine(stringResource(R.string.debt_to), memberLabel(operation.creditorUserId, me?.id, members))
                Text(stringResource(operation.state.labelRes()))
            }
            if (operation.state == DebtOperationState.PENDING) Text(stringResource(R.string.debt_confirmation_rule))
            if (current && idle && operation.state == DebtOperationState.PENDING && operation.creditorUserId == me?.id) {
                Submit(stringResource(R.string.flow_confirm)) { decision = RequestDecision.CONFIRM }
                Option(stringResource(R.string.flow_reject)) { decision = RequestDecision.REJECT }
            }
            decision?.let { chosen ->
                val title =
                    if (chosen ==
                        RequestDecision.CONFIRM
                    ) {
                        stringResource(R.string.debt_request_confirm)
                    } else {
                        stringResource(R.string.debt_request_reject)
                    }
                ConfirmAction(title, { decision = null }, {
                    decision = null
                    if (current && idle) model.decide(operation, chosen)
                })
            }
        }
    }
}

@Composable
internal fun BuyoutsScreen(
    onBack: () -> Unit,
    onOpen: (BuyoutId) -> Unit,
    model: FinanceViewModel = hiltViewModel(),
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    FlowPage(stringResource(R.string.buyout_offers), onBack) {
        ReadPane(model.buyouts, model::refresh) { offers, _ ->
            val related = offers.filter { it.buyerUserId == me?.id || it.sellerUserId == me?.id }
            if (related.isEmpty()) Text(stringResource(R.string.buyout_no_offers))
            related.forEach { offer ->
                val other = if (offer.buyerUserId == me?.id) offer.sellerUserId else offer.buyerUserId
                SummaryRow(
                    title = offer.productName ?: memberLabel(other, me?.id, members),
                    subtitle = stringResource(offer.state.labelRes()),
                    trailing = { Text(offer.price.rubles()) },
                ) { onOpen(offer.id) }
            }
        }
    }
}

@Composable
internal fun BuyoutScreen(
    id: BuyoutId,
    onBack: () -> Unit,
    model: FinanceViewModel = hiltViewModel(),
) {
    val me by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    val flow = remember(id) { model.buyout(id) }
    var action by remember { mutableStateOf<BuyoutAction?>(null) }
    FlowPage(stringResource(R.string.buyout_offer), onBack, model) {
        val idle = ActionFeedback(model, verify = { model.verifyBuyout(id) })
        ReadPane(flow, model::refresh) { offer, current ->
            Text(stringResource(offer.state.labelRes()), style = MaterialTheme.typography.titleMedium)
            SummaryCard {
                offer.productName?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                val quantity =
                    offer.productUnit?.let { unit ->
                        stringResource(R.string.quantity_with_unit, offer.agreedQuantity.value, stringResource(unit.labelRes()))
                    } ?: offer.agreedQuantity.value.toString()
                DetailLine(stringResource(R.string.buyout_stock), quantity)
                DetailLine(stringResource(R.string.buyout_seller), memberLabel(offer.sellerUserId, me?.id, members))
                DetailLine(stringResource(R.string.buyout_buyer), memberLabel(offer.buyerUserId, me?.id, members))
                DetailLine(stringResource(R.string.purchase_split), stringResource(offer.newSplit.labelRes()))
                Text(offer.price.rubles(), style = MaterialTheme.typography.headlineSmall)
            }
            val actions = buyoutActions(offer.state, me?.id == offer.sellerUserId, me?.id == offer.buyerUserId)
            if (idle && current) {
                actions.forEachIndexed { index, next ->
                    val label = stringResource(next.labelRes())
                    if (index == 0) Submit(label) { action = next } else Option(label) { action = next }
                }
            }
            action?.let { next ->
                ConfirmAction(stringResource(next.labelRes()), { action = null }, {
                    action = null
                    if (idle && current && next in actions) model.act(offer, next)
                }) { Text(stringResource(R.string.buyout_price, offer.price.rubles())) }
            }
        }
    }
}
