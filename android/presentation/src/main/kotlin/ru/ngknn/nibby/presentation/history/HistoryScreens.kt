package ru.ngknn.nibby.presentation.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryKind
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.StockMovement
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.history.GetHistoryUseCase
import ru.ngknn.nibby.domain.usecase.stock.CancelConsumptionUseCase
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.finance.labelRes
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.ConfirmAction
import ru.ngknn.nibby.presentation.flow.Field
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.ReadPane
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.SummaryCard
import ru.ngknn.nibby.presentation.flow.SummaryRow
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.flow.allPages
import ru.ngknn.nibby.presentation.flow.confirmedByServer
import ru.ngknn.nibby.presentation.flow.displayDate
import ru.ngknn.nibby.presentation.flow.displayTime
import ru.ngknn.nibby.presentation.flow.labelRes
import ru.ngknn.nibby.presentation.flow.memberLabel
import ru.ngknn.nibby.presentation.flow.rubles
import ru.ngknn.nibby.presentation.flow.userDate
import ru.ngknn.nibby.presentation.navigation.GroupGraph
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import ru.ngknn.nibby.presentation.ui.theme.NibbySpacing
import java.time.ZoneId
import javax.inject.Inject

/** Читает историю группы и отправляет запрос отмены списания */
@HiltViewModel
internal class HistoryViewModel(
    route: GroupGraph,
    saved: SavedStateHandle,
    session: ObserveSessionUseCase,
    private val history: GetHistoryUseCase,
    getMembers: GetMembersUseCase,
    private val cancel: CancelConsumptionUseCase,
) : ActionViewModel(session, saved) {
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        history: GetHistoryUseCase,
        getMembers: GetMembersUseCase,
        cancel: CancelConsumptionUseCase,
    ) : this(
        saved.toRoute<GroupGraph>(),
        saved,
        session,
        history,
        getMembers,
        cancel,
    )

    private val group = route.groupId.groupIdOrNull()
    val members = watch(group) { id -> allPages { getMembers(id, page = it) } }
    val events = watch(group) { id -> allPages { history(id, page = it) } }

    override suspend fun verifyState() = group?.let { id -> allPages { history(id, page = it) }.confirmedByServer() } == true

    /** Отменяет собственное списание из актуального журнала */
    fun cancel(
        event: HistoryEvent,
        reason: String,
    ) {
        val scope = group ?: return
        val stock = event.details as? HistoryDetails.Stock ?: return
        val movement = stock.movement as? StockMovement.Consumption ?: return
        if (movement.authorUserId != user.value?.id || movement.cancellationId != null) return
        val snapshot = (events.value as? ReadState.Data)?.takeIf { it.freshness == Freshness.CURRENT }?.snapshot?.value
        if (event !in snapshot.orEmpty()) return
        val input = CancelConsumptionInput(movement.id, reason)
        command(UiText(R.string.history_cancel_named, stock.name, movement.quantity.value)) { cancel(scope, input, it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HistoryScreen(
    model: HistoryViewModel,
    onEvent: (HistoryEventId) -> Unit,
) {
    val profile by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val people = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    var filter by remember { mutableStateOf(HistorySection.ALL) }
    FlowPage(stringResource(R.string.history)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(NibbySpacing.small)) {
            HistorySection.entries.forEach { section ->
                FilterChip(selected = filter == section, onClick = { filter = section }, label = { Text(stringResource(section.title)) })
            }
        }
        ReadPane(model.events, model::refresh) { events, _ ->
            val rows = events.filter { filter.accepts(it) }
            if (rows.isEmpty()) Text(stringResource(R.string.history_empty))
            rows.groupBy { it.createdAt.userDate(ZoneId.systemDefault()) }.forEach { (day, entries) ->
                Text(day.displayDate(), style = MaterialTheme.typography.titleMedium)
                entries.forEach { event ->
                    val actor = memberLabel(event.actorUserId, profile?.id, people)
                    SummaryRow(
                        title = "$actor · ${event.title()}",
                        subtitle = event.createdAt.displayTime(),
                        leading = { Icon(painterResource(event.icon()), null) },
                        trailing = event.amount?.let { amount -> { Text(amount.rubles()) } },
                    ) { onEvent(event.id) }
                }
            }
        }
    }
}

@Composable
internal fun HistoryEventScreen(
    id: HistoryEventId,
    onBack: () -> Unit,
    onLot: (LotId) -> Unit,
    onDebtRequest: (DebtOperationId) -> Unit,
    onBuyout: (BuyoutId) -> Unit,
    model: HistoryViewModel = hiltViewModel(),
) {
    val profile by model.user.collectAsStateWithLifecycle()
    val roster by model.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    var confirm by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    FlowPage(stringResource(R.string.history_details), onBack, model) {
        val idle = ActionFeedback(model)
        ReadPane(model.events, model::refresh) { events, current ->
            val event = events.find { it.id == id }
            if (event == null) {
                Text(stringResource(R.string.history_missing))
            } else {
                SummaryCard {
                    Text(event.title(), style = MaterialTheme.typography.titleLarge)
                    Text(memberLabel(event.actorUserId, profile?.id, members))
                    Text(event.createdAt.displayTime())
                    event.quantity?.let { quantity ->
                        val unit =
                            when (val details = event.details) {
                                is HistoryDetails.Purchase -> details.purchase.unit
                                is HistoryDetails.Stock -> details.unit
                                is HistoryDetails.BuyoutDetails -> details.buyout.productUnit
                                else -> null
                            }
                        if (unit == null) {
                            Text(stringResource(R.string.history_quantity, quantity.value))
                        } else {
                            Text(stringResource(R.string.quantity_with_unit, quantity.value, stringResource(unit.labelRes())))
                        }
                    }
                    event.amount?.let { Text(stringResource(R.string.history_amount, it.rubles())) }
                    event.reason?.let { Text(stringResource(R.string.history_reason, it)) }
                }
                when (val details = event.details) {
                    is HistoryDetails.Purchase -> {
                        if (idle) Option(stringResource(R.string.history_open_purchase)) { onLot(details.purchase.id) }
                    }

                    is HistoryDetails.Stock -> {
                        if (idle) Option(stringResource(R.string.history_open_purchase)) { onLot(details.lotId) }
                        val movement = details.movement as? StockMovement.Consumption
                        if (current && idle && movement != null && movement.authorUserId == profile?.id &&
                            movement.cancellationId == null
                        ) {
                            Submit(stringResource(R.string.history_cancel_stock)) { confirm = true }
                        }
                    }

                    is HistoryDetails.Debt -> {
                        Text(stringResource(details.operation.state.labelRes()))
                        if (idle) Option(stringResource(R.string.history_open_request)) { onDebtRequest(details.operation.id) }
                    }

                    is HistoryDetails.BuyoutDetails -> {
                        Text(stringResource(details.buyout.state.labelRes()))
                        if (idle) Option(stringResource(R.string.history_open_offer)) { onBuyout(details.buyout.id) }
                    }

                    else -> {
                        Unit
                    }
                }
                if (confirm) {
                    ConfirmAction(stringResource(R.string.history_cancel_confirm), { confirm = false }, {
                        confirm = false
                        if (current && idle) model.cancel(event, reason)
                    }) { Field(stringResource(R.string.history_cancel_reason), reason, { reason = it }) }
                }
            }
        }
    }
}

private enum class HistorySection(
    val title: Int,
) {
    ALL(R.string.inventory_filter_all),
    PURCHASE(R.string.history_purchases),
    STOCK(R.string.history_consumption),
    DEBT(R.string.history_debt),
    BUYOUT(R.string.history_buyout),
    GROUP(R.string.group),
    ;

    fun accepts(event: HistoryEvent): Boolean =
        when (this) {
            ALL -> true
            PURCHASE -> event.details is HistoryDetails.Purchase
            STOCK -> event.details is HistoryDetails.Stock
            DEBT -> event.details is HistoryDetails.Debt
            BUYOUT -> event.details is HistoryDetails.BuyoutDetails
            GROUP -> event.details is HistoryDetails.GroupAction
        }
}

@Composable
private fun HistoryEvent.title(): String {
    val action =
        when (kind) {
            HistoryKind.CREATE_GROUP -> R.string.history_created_group
            HistoryKind.JOIN_GROUP -> R.string.history_joined_group
            HistoryKind.LEAVE_GROUP -> R.string.group_exit
            HistoryKind.EXCLUDE_MEMBER -> R.string.history_member_removed
            HistoryKind.TRANSFER_ADMIN -> R.string.history_admin_transfer
            HistoryKind.ROTATE_INVITATION -> R.string.history_invite_renewed
            HistoryKind.CREATE_PURCHASE -> R.string.purchase_new
            HistoryKind.UPDATE_PURCHASE -> R.string.history_purchase_edited
            HistoryKind.DELETE_PURCHASE -> R.string.history_purchase_deleted
            HistoryKind.RECORD_CONSUMPTION -> R.string.history_stock_used
            HistoryKind.CANCEL_CONSUMPTION -> R.string.history_stock_restored
            HistoryKind.DISCARD -> R.string.history_stock_discarded
            HistoryKind.TAKE -> R.string.history_stock_taken
            HistoryKind.GIVE_TO_GROUP -> R.string.history_stock_given
            HistoryKind.BUYOUT, HistoryKind.BUYOUT_CONFIRM_PAYMENT -> R.string.buyout_completed
            HistoryKind.CREATE_DEBT_OPERATION -> R.string.debt_request
            HistoryKind.RESOLVE_DEBT_OPERATION -> R.string.history_debt_resolution
            HistoryKind.PROPOSE_BUYOUT -> R.string.buyout_offer
            HistoryKind.BUYOUT_ACCEPT -> R.string.history_buyout_accepted
            HistoryKind.BUYOUT_REJECT -> R.string.history_buyout_rejected
            HistoryKind.BUYOUT_MARK_PAID -> R.string.history_buyout_paid
            HistoryKind.BUYOUT_REJECT_PAYMENT -> R.string.history_buyout_payment_rejected
            HistoryKind.STALE_BUYOUT -> R.string.buyout_stale
            HistoryKind.CANCEL_BUYOUT -> R.string.history_buyout_canceled
            else -> R.string.history_group_event
        }
    val name =
        when (val data = details) {
            is HistoryDetails.Purchase -> data.purchase.name
            is HistoryDetails.Stock -> data.name
            else -> null
        }
    val label = stringResource(action)
    return name?.let { "$label · $it" } ?: label
}

private fun HistoryEvent.icon(): Int =
    when (details) {
        is HistoryDetails.Purchase -> R.drawable.nibby_ic_plus
        is HistoryDetails.Debt, is HistoryDetails.BuyoutDetails -> R.drawable.nibby_ic_wallet
        is HistoryDetails.GroupAction -> R.drawable.nibby_ic_users
        else -> R.drawable.nibby_ic_history
    }
