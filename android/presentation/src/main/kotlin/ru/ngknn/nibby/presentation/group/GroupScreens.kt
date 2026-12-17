package ru.ngknn.nibby.presentation.group

import android.content.ClipData
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.InventoryBlocker
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.CreateHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.DeleteHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.ExcludeMemberUseCase
import ru.ngknn.nibby.domain.usecase.group.GetExitConditionsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.group.JoinHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.LeaveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.RefreshInvitationCodeUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.TransferAdminUseCase
import ru.ngknn.nibby.domain.usecase.stock.DisposeRemainingUseCase
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.ConfirmAction
import ru.ngknn.nibby.presentation.flow.DestructiveOption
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
import ru.ngknn.nibby.presentation.flow.memberLabel
import ru.ngknn.nibby.presentation.flow.serverRead
import ru.ngknn.nibby.presentation.navigation.GroupGraph
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import javax.inject.Inject

/** Создает группу или вступает в нее после подтверждения сервера */
@HiltViewModel
internal class GroupEntryViewModel
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        private val getGroups: GetGroupsUseCase,
        private val create: CreateHouseholdUseCase,
        private val join: JoinHouseholdUseCase,
        private val select: SwitchHouseholdUseCase,
    ) : ActionViewModel(session, saved) {
        override suspend fun verifyState() = getGroups.all().confirmedByServer()

        /** Создает группу или вступает в нее по введенному коду */
        fun submit(
            value: String,
            creating: Boolean,
        ) = command(if (creating) UiText(R.string.group_create_named, value.trim()) else UiText(R.string.group_join_title)) { context ->
            if (creating) {
                create(value, context).also { if (it is Outcome.Success) select(it.value.id) }
            } else {
                join(value, context).also { if (it is Outcome.Success) select(it.value.groupId) }
            }
        }
    }

@Composable
internal fun GroupEntryScreen(
    creating: Boolean,
    onBack: () -> Unit,
    onDone: () -> Unit,
    model: GroupEntryViewModel = hiltViewModel(),
) {
    var value by remember { mutableStateOf("") }
    val title = if (creating) stringResource(R.string.create_group) else stringResource(R.string.group_join_title)
    val state by model.actionState.collectAsStateWithLifecycle()
    val error = (state as? ActionState.Failed)?.error
    FlowPage(title, onBack, model) {
        Text(if (creating) stringResource(R.string.group_intro) else stringResource(R.string.group_join_hint))
        Field(
            if (creating) stringResource(R.string.group_name) else stringResource(R.string.group_invitation),
            value,
            {
                value = it
                model.clearResult()
            },
            if (error is DomainError.Validation || error is DomainError.InvalidInvitation) {
                if (creating) {
                    stringResource(R.string.group_name_error)
                } else {
                    stringResource(R.string.group_invite_error)
                }
            } else {
                null
            },
            enabled = !state.locked,
        )
        Submit(title, ActionFeedback(model, onDone)) { model.submit(value, creating) }
    }
}

/** Загружает сведения о группе и отправляет команды управления */
@HiltViewModel
internal class GroupManageViewModel(
    route: GroupGraph,
    saved: SavedStateHandle,
    session: ObserveSessionUseCase,
    private val getGroup: GetHouseholdUseCase,
    private val getGroups: GetGroupsUseCase,
    private val getMembers: GetMembersUseCase,
    private val getExit: GetExitConditionsUseCase,
    private val invite: RefreshInvitationCodeUseCase,
    private val transfer: TransferAdminUseCase,
    private val exclude: ExcludeMemberUseCase,
    private val leave: LeaveHouseholdUseCase,
    private val delete: DeleteHouseholdUseCase,
    private val dispose: DisposeRemainingUseCase,
) : ActionViewModel(session, saved) {
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        getGroup: GetHouseholdUseCase,
        getGroups: GetGroupsUseCase,
        getMembers: GetMembersUseCase,
        getExit: GetExitConditionsUseCase,
        invite: RefreshInvitationCodeUseCase,
        transfer: TransferAdminUseCase,
        exclude: ExcludeMemberUseCase,
        leave: LeaveHouseholdUseCase,
        delete: DeleteHouseholdUseCase,
        dispose: DisposeRemainingUseCase,
    ) : this(
        saved.toRoute<GroupGraph>(),
        saved,
        session,
        getGroup,
        getGroups,
        getMembers,
        getExit,
        invite,
        transfer,
        exclude,
        leave,
        delete,
        dispose,
    )

    private val id = route.groupId.groupIdOrNull()
    val group = watch(id) { getGroup(it) }
    val members = watch(id) { group -> allPages { getMembers(group, page = it) } }
    val exitConditions = watch(id) { getExit(it) }

    override suspend fun verifyState() = verifyGroup(checkExit = false)

    /** Проверяет условия выхода после неизвестного результата */
    suspend fun verifyExit() = verifyGroup(checkExit = true)

    private suspend fun verifyGroup(checkExit: Boolean): Boolean {
        val groupId = id ?: return false
        val groups = getGroups.all().serverRead() as? ReadState.Data ?: return false
        if (groups.freshness != Freshness.CURRENT) return false
        if (groups.snapshot.value.items
                .none { it.id == groupId }
        ) {
            return true
        }
        return if (checkExit) {
            getExit(groupId).confirmedByServer()
        } else {
            getGroup(groupId).confirmedByServer() && allPages { getMembers(groupId, page = it) }.confirmedByServer()
        }
    }

    private fun groupName() =
        (group.value as? ReadState.Data)
            ?.snapshot
            ?.value
            ?.group
            ?.name
            .orEmpty()

    /** Запрашивает новый код приглашения */
    fun rotate() {
        id?.let { group -> command(UiText(R.string.group_renew_named, groupName())) { invite(group, it) } }
    }

    /** Передает выбранному участнику права администратора */
    fun transfer(
        member: Membership,
        label: String,
    ) {
        id?.let { group -> command(UiText(R.string.group_transfer_named, label)) { transfer(group, member.userId, it) } }
    }

    /** Запрашивает исключение выбранного участника */
    fun exclude(
        member: Membership,
        label: String,
    ) {
        id?.let { group -> command(UiText(R.string.group_remove_named, label)) { exclude(group, member.userId, it) } }
    }

    /** Запрашивает выход из текущей группы */
    fun leave() {
        id?.let { group -> command(UiText(R.string.group_leave_named, groupName())) { leave(group, it) } }
    }

    /** Запрашивает удаление текущей группы */
    fun delete() {
        id?.let { group -> command(UiText(R.string.group_delete_named, groupName())) { delete(group, it) } }
    }

    /** Передает остаток группе или выводит его из общего учета */
    fun resolve(
        blocker: InventoryBlocker,
        give: Boolean,
    ) {
        val group = id ?: return
        val current = (exitConditions.value as? ReadState.Data)?.takeIf { it.freshness == Freshness.CURRENT }?.snapshot?.value
        if (blocker !in current?.ownedRemainders.orEmpty()) return
        val input =
            DispositionInput(blocker.lotId, blocker.periodId, if (give) DispositionAction.GiveToGroup() else DispositionAction.Take())
        val action = if (give) R.string.group_give else R.string.group_take
        command(
            UiText(
                R.string.group_stock_action,
                UiText(action),
                blocker.remainingQuantity.value,
                blocker.lotId.value
                    .toString()
                    .take(8),
            ),
        ) {
            dispose(group, input, it)
        }
    }
}

@Composable
internal fun GroupManageContent(
    model: GroupManageViewModel,
    onExit: () -> Unit,
    onProfile: () -> Unit,
    onBuyouts: () -> Unit,
    onMember: (UserId) -> Unit,
    onInvite: () -> Unit,
) {
    val user by model.user.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Pair<UiText, () -> Unit>?>(null) }
    val idle = ActionFeedback(model)
    ReadPane(model.group, model::refresh) { details, current ->
        val admin = details.group.myRole == GroupRole.ADMIN
        Text(stringResource(R.string.group_members), style = MaterialTheme.typography.titleLarge)
        ReadPane(model.members, model::refresh) { members, _ ->
            members.forEach { member ->
                val role = stringResource(if (member.role == GroupRole.ADMIN) R.string.group_admin else R.string.group_member)
                SummaryRow(
                    title = if (member.userId == user?.id) member.displayName else memberLabel(member.userId, user?.id, members),
                    subtitle = if (member.userId == user?.id) stringResource(R.string.group_self_role, role) else role,
                    leading = {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    member.displayName
                                        .trim()
                                        .take(1)
                                        .uppercase(),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    },
                    onClick = if (idle && member.userId != user?.id) ({ onMember(member.userId) }) else null,
                )
            }
        }
        Text(stringResource(R.string.group_actions), style = MaterialTheme.typography.titleLarge)
        if (admin && idle && current && details.invitationCode != null) {
            SummaryRow(
                title = stringResource(R.string.group_invite),
                subtitle = stringResource(R.string.group_share_code),
                leading = { Icon(painterResource(R.drawable.nibby_ic_users), null) },
                onClick = onInvite,
            )
        }
        if (admin && idle && current) {
            DestructiveOption(stringResource(R.string.group_delete)) { confirm = UiText(R.string.group_delete_confirm) to model::delete }
        }
    }
    if (idle) {
        Option(stringResource(R.string.buyout_offers), onBuyouts)
        DestructiveOption(stringResource(R.string.group_leave), onClick = onExit)
        Option(stringResource(R.string.account_profile), onProfile)
    }
    confirm?.let { (title, send) ->
        ConfirmAction(title.resolve(), { confirm = null }, {
            confirm = null
            send()
        })
    }
}

/** Показывает действующий код группы и подтверждает его копирование */
@Composable
internal fun GroupInvitationScreen(
    model: GroupManageViewModel,
    onBack: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val notices = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val copied = stringResource(R.string.group_code_copied)
    var confirm by remember { mutableStateOf(false) }
    FlowPage(stringResource(R.string.group_invitation), onBack, model) {
        val editable = ActionFeedback(model)
        ReadPane(model.group, model::refresh) { details, current ->
            val code = details.invitationCode
            if (code != null && current) {
                Text(stringResource(R.string.group_invite_current))
                SummaryCard { SelectionContainer { Text(code.value, style = MaterialTheme.typography.titleLarge) } }
                Text(stringResource(R.string.group_invite_rotation))
                if (editable) {
                    Option(stringResource(R.string.group_copy_code)) {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, code.value)))
                            notices.currentSnackbarData?.dismiss()
                            notices.showSnackbar(copied)
                        }
                    }
                }
                Submit(stringResource(R.string.group_rotate_code), editable) { confirm = true }
            } else if (current) {
                Text(stringResource(R.string.access_error))
            }
        }
        SnackbarHost(notices)
        if (confirm) {
            ConfirmAction(stringResource(R.string.group_renew_confirm), { confirm = false }, {
                confirm = false
                if (editable) model.rotate()
            })
        }
    }
}

@Composable
internal fun ExitGroupScreen(
    model: GroupManageViewModel,
    onBack: () -> Unit,
    onDebts: () -> Unit,
    onAdmin: () -> Unit,
    onLot: (LotId) -> Unit,
) {
    var confirm by remember { mutableStateOf<Pair<UiText, () -> Unit>?>(null) }
    FlowPage(stringResource(R.string.group_exit), onBack, model) {
        val idle = ActionFeedback(model, verify = model::verifyExit)
        ReadPane(model.exitConditions, model::refresh) { state, current ->
            if (idle && state.debtPairs.isNotEmpty()) Option(stringResource(R.string.group_debts), onDebts)
            if (idle && state.adminTransferRequired) Option(stringResource(R.string.group_admin_transfer), onAdmin)
            if (state.ownedRemainders.isNotEmpty()) Text(stringResource(R.string.group_stock), style = MaterialTheme.typography.titleLarge)
            state.ownedRemainders.forEach { blocker ->
                if (idle) Option(stringResource(R.string.group_open_lot, blocker.remainingQuantity.value)) { onLot(blocker.lotId) }
                if (idle && current) {
                    Option(stringResource(R.string.group_take)) {
                        confirm =
                            UiText(R.string.group_take_confirm) to { model.resolve(blocker, false) }
                    }
                    Option(stringResource(R.string.group_give)) {
                        confirm =
                            UiText(R.string.group_give_confirm) to { model.resolve(blocker, true) }
                    }
                }
            }
            if (state.pendingRequests > 0) Text(stringResource(R.string.group_pending_cancel))
            if (state.canLeave && state.ownedRemainders.isEmpty()) {
                DestructiveOption(stringResource(R.string.group_leave), idle && current) {
                    confirm =
                        UiText(R.string.group_leave_confirm) to model::leave
                }
            }
        }
        confirm?.let { (title, send) ->
            ConfirmAction(title.resolve(), { confirm = null }, {
                confirm = null
                send()
            })
        }
    }
}
