package ru.ngknn.nibby.presentation.finance

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.model.buyout.ProposalDecision
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ConfirmBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutRequestsUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.MarkBuyoutPaidUseCase
import ru.ngknn.nibby.domain.usecase.buyout.RejectBuyoutPaymentUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ResolveBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.finance.ConfirmRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.ForgiveDebtUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtsUseCase
import ru.ngknn.nibby.domain.usecase.finance.RecordRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RejectRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RequestForgivenessUseCase
import ru.ngknn.nibby.domain.usecase.finance.ResolveForgivenessUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.flow.allPages
import ru.ngknn.nibby.presentation.flow.confirmedByServer
import ru.ngknn.nibby.presentation.navigation.GroupGraph
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import javax.inject.Inject

/** Загружает долги и выкупы и выполняет финансовые команды */
@HiltViewModel
internal class FinanceViewModel(
    route: GroupGraph,
    saved: SavedStateHandle,
    session: ObserveSessionUseCase,
    getDebts: GetDebtsUseCase,
    getMembers: GetMembersUseCase,
    getRequests: GetDebtRequestsUseCase,
    getBuyouts: GetBuyoutRequestsUseCase,
    private val details: GetDebtDetailsUseCase,
    private val request: GetDebtRequestDetailsUseCase,
    private val buyout: GetBuyoutUseCase,
    private val repay: RecordRepaymentUseCase,
    private val askForgiveness: RequestForgivenessUseCase,
    private val forgive: ForgiveDebtUseCase,
    private val confirmRepayment: ConfirmRepaymentUseCase,
    private val rejectRepayment: RejectRepaymentUseCase,
    private val resolveForgiveness: ResolveForgivenessUseCase,
    private val resolveBuyout: ResolveBuyoutUseCase,
    private val markPaid: MarkBuyoutPaidUseCase,
    private val confirmPaid: ConfirmBuyoutUseCase,
    private val rejectPayment: RejectBuyoutPaymentUseCase,
) : ActionViewModel(session, saved) {
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        getDebts: GetDebtsUseCase,
        getMembers: GetMembersUseCase,
        getRequests: GetDebtRequestsUseCase,
        getBuyouts: GetBuyoutRequestsUseCase,
        details: GetDebtDetailsUseCase,
        request: GetDebtRequestDetailsUseCase,
        buyout: GetBuyoutUseCase,
        repay: RecordRepaymentUseCase,
        askForgiveness: RequestForgivenessUseCase,
        forgive: ForgiveDebtUseCase,
        confirmRepayment: ConfirmRepaymentUseCase,
        rejectRepayment: RejectRepaymentUseCase,
        resolveForgiveness: ResolveForgivenessUseCase,
        resolveBuyout: ResolveBuyoutUseCase,
        markPaid: MarkBuyoutPaidUseCase,
        confirmPaid: ConfirmBuyoutUseCase,
        rejectPayment: RejectBuyoutPaymentUseCase,
    ) : this(
        saved.toRoute<GroupGraph>(),
        saved,
        session,
        getDebts,
        getMembers,
        getRequests,
        getBuyouts,
        details,
        request,
        buyout,
        repay,
        askForgiveness,
        forgive,
        confirmRepayment,
        rejectRepayment,
        resolveForgiveness,
        resolveBuyout,
        markPaid,
        confirmPaid,
        rejectPayment,
    )

    private val group = route.groupId.groupIdOrNull()
    val members = watch(group) { id -> allPages { getMembers(id, page = it) } }
    val debts = watch(group) { id -> allPages { getDebts(id, it) } }
    val requests = watch(group) { id -> allPages { getRequests(id, page = it) } }
    val buyouts = watch(group) { id -> allPages { getBuyouts(id, it) } }

    /** Наблюдает страницу начислений по указанному участнику */
    fun details(
        other: UserId,
        page: PageRequest,
    ) = watch(group) { details(it, other, page) }

    /** Наблюдает выбранный запрос по долгу */
    fun request(id: DebtOperationId) = watch(group) { request(it, id) }

    /** Наблюдает выбранное предложение о выкупе */
    fun buyout(id: BuyoutId) = watch(group) { buyout(it, id) }

    /** Перечитывает текущий баланс с сервера */
    suspend fun verifyDebt(
        other: UserId,
        page: PageRequest,
    ) = group?.let { details(it, other, page).confirmedByServer() } == true

    /** Перечитывает состояние запроса по долгу */
    suspend fun verifyRequest(id: DebtOperationId) = group?.let { request(it, id).confirmedByServer(allowMissing = true) } == true

    /** Перечитывает состояние предложения о выкупе */
    suspend fun verifyBuyout(id: BuyoutId) = group?.let { buyout(it, id).confirmedByServer(allowMissing = true) } == true

    /** Отправляет выбранное действие по подтвержденной паре должников */
    fun send(
        pair: DebtPair,
        amount: MoneyMinor,
        intent: DebtIntent,
        otherName: String,
    ) {
        val scope = group ?: return
        val debtor = pair.debtorUserId ?: return
        val creditor = pair.creditorUserId ?: return
        if (amount.value !in 1..pair.amount.value) return
        val terms = DebtTerms(debtor, creditor, amount)
        command(UiText(R.string.summary_three, UiText(intent.labelRes()), otherName, amount)) {
            when (intent) {
                DebtIntent.RecordRepayment -> repay(scope, terms, it)
                DebtIntent.RequestForgiveness -> askForgiveness(scope, terms, it)
                DebtIntent.Forgive -> forgive(scope, terms, it)
            }
        }
    }

    /** Отправляет решение по версии запроса */
    fun decide(
        operation: DebtOperation,
        decision: RequestDecision,
    ) {
        val scope = group ?: return
        val target = DebtDecisionTarget(operation.id, operation.kind, operation.version)
        val verb = if (decision == RequestDecision.CONFIRM) R.string.flow_confirm else R.string.flow_reject
        command(UiText(R.string.debt_decide_summary, UiText(verb), UiText(operation.kind.labelRes()), operation.amount)) {
            when {
                operation.kind == DebtOperationKind.FORGIVENESS -> resolveForgiveness(scope, target, decision, context = it)
                decision == RequestDecision.CONFIRM -> confirmRepayment(scope, target, context = it)
                else -> rejectRepayment(scope, target, context = it)
            }
        }
    }

    /** Выполняет выбранный шаг по версии предложения */
    fun act(
        offer: Buyout,
        action: BuyoutAction,
    ) {
        val scope = group ?: return
        val target = BuyoutTarget(offer.id, offer.version)
        command(UiText(R.string.buyout_action_summary, UiText(action.labelRes()), offer.agreedQuantity.value, offer.price)) {
            when (action) {
                BuyoutAction.ACCEPT -> resolveBuyout(scope, target, ProposalDecision.ACCEPT, it)
                BuyoutAction.REJECT -> resolveBuyout(scope, target, ProposalDecision.REJECT, it)
                BuyoutAction.MARK_PAID -> markPaid(scope, target, it)
                BuyoutAction.REJECT_PAYMENT -> rejectPayment(scope, target, it)
                BuyoutAction.CONFIRM_PAYMENT -> confirmPaid(scope, target, it)
            }
        }
    }
}
