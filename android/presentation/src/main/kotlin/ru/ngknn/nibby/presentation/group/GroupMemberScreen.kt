package ru.ngknn.nibby.presentation.group

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.finance.FinanceViewModel
import ru.ngknn.nibby.presentation.flow.ActionFeedback
import ru.ngknn.nibby.presentation.flow.ConfirmAction
import ru.ngknn.nibby.presentation.flow.DestructiveOption
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.ReadPane
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.SummaryCard
import ru.ngknn.nibby.presentation.flow.memberLabel
import ru.ngknn.nibby.presentation.flow.rubles

/** Показывает баланс с участником и действия администратора */
@Composable
internal fun GroupMemberScreen(
    target: UserId,
    onBack: () -> Unit,
    onDebt: () -> Unit,
    group: GroupManageViewModel,
    finance: FinanceViewModel,
) {
    val user by group.user.collectAsStateWithLifecycle()
    val roster by group.members.collectAsStateWithLifecycle()
    val members = (roster as? ReadState.Data)?.snapshot?.value.orEmpty()
    val member = members.find { it.userId == target }
    val label = memberLabel(target, user?.id, members)
    var pending by remember { mutableStateOf<MemberAction?>(null) }
    val title = if (member == null) label else stringResource(R.string.group_member_title, label)
    FlowPage(title, onBack, group) {
        val editable = ActionFeedback(group, onDone = onBack)
        ReadPane(group.group, group::refresh) { household, groupCurrent ->
            Text(household.group.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (member == null) {
                if (roster is ReadState.Data) Text(stringResource(R.string.access_error))
                ReadPane(group.members, group::refresh) { _, _ -> }
            } else {
                ReadPane(finance.debts, finance::refresh) { pairs, debtsCurrent ->
                    val related = pairs.filter { it.debtorUserId == target || it.creditorUserId == target }
                    val account = user?.id
                    val balance = related.find { it.debtorUserId == account || it.creditorUserId == account }
                    SummaryCard {
                        val detail =
                            if (balance == null) {
                                stringResource(R.string.debt_no_debts)
                            } else if (balance.debtorUserId == account) {
                                stringResource(R.string.debt_outgoing_amount, balance.amount.rubles())
                            } else {
                                stringResource(R.string.debt_incoming_amount, balance.amount.rubles())
                            }
                        Text(detail, style = MaterialTheme.typography.titleLarge)
                    }
                    val admin = household.group.myRole == GroupRole.ADMIN && target != account
                    if (admin && related.isNotEmpty()) {
                        SummaryCard { Text(stringResource(R.string.group_member_debt_blocks_removal)) }
                    }
                    if (editable) Submit(stringResource(R.string.group_view_balance), onClick = onDebt)
                    val ready = editable && admin && groupCurrent && (roster as? ReadState.Data)?.freshness == Freshness.CURRENT
                    if (ready) {
                        Option(stringResource(R.string.group_admin_transfer)) { pending = MemberAction.TRANSFER }
                        if (debtsCurrent && related.isEmpty()) {
                            DestructiveOption(stringResource(R.string.group_exclude)) { pending = MemberAction.EXCLUDE }
                        }
                    }
                    pending?.let { action ->
                        ConfirmAction(stringResource(action.confirmation, label), { pending = null }, {
                            pending = null
                            if (ready) {
                                when (action) {
                                    MemberAction.TRANSFER -> group.transfer(member, label)
                                    MemberAction.EXCLUDE -> if (debtsCurrent && related.isEmpty()) group.exclude(member, label) else Unit
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}

private enum class MemberAction(
    val confirmation: Int,
) {
    TRANSFER(R.string.group_admin_confirm),
    EXCLUDE(R.string.group_exclude_confirm),
}
