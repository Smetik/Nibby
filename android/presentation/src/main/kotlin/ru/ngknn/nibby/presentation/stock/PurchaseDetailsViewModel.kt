package ru.ngknn.nibby.presentation.stock

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.FieldIssue
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionQuote
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ProposeBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.stock.DeletePurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.DisposeRemainingUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.PreviewConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.RecordConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.UpdatePurchaseUseCase
import ru.ngknn.nibby.domain.validation.InputValidation
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.flow.allPages
import ru.ngknn.nibby.presentation.flow.confirmedByServer
import ru.ngknn.nibby.presentation.flow.labelRes
import ru.ngknn.nibby.presentation.navigation.LotDetails
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import ru.ngknn.nibby.presentation.navigation.uuidOrNull
import javax.inject.Inject

/** Читает партию и выполняет действия с ее подтвержденным остатком */
@HiltViewModel
internal class PurchaseDetailsViewModel(
    route: LotDetails,
    saved: SavedStateHandle,
    session: ObserveSessionUseCase,
    private val getPurchase: GetPurchaseUseCase,
    getMembers: GetMembersUseCase,
    private val consume: RecordConsumptionUseCase,
    private val preview: PreviewConsumptionUseCase,
    private val dispose: DisposeRemainingUseCase,
    private val update: UpdatePurchaseUseCase,
    private val delete: DeletePurchaseUseCase,
    private val propose: ProposeBuyoutUseCase,
) : ActionViewModel(session, saved) {
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        getPurchase: GetPurchaseUseCase,
        getMembers: GetMembersUseCase,
        consume: RecordConsumptionUseCase,
        preview: PreviewConsumptionUseCase,
        dispose: DisposeRemainingUseCase,
        update: UpdatePurchaseUseCase,
        delete: DeletePurchaseUseCase,
        propose: ProposeBuyoutUseCase,
    ) : this(
        saved.toRoute<LotDetails>(),
        saved,
        session,
        getPurchase,
        getMembers,
        consume,
        preview,
        dispose,
        update,
        delete,
        propose,
    )

    private val group = route.groupId.groupIdOrNull()
    private val id = route.lotId.uuidOrNull()?.let(::LotId)
    val openConsumption = route.consume
    val lot =
        watch {
            if (group == null || id == null) {
                flowOf(ReadState.Unavailable(DomainError.Protocol()))
            } else {
                getPurchase(group, id)
            }
        }
    val members = watch(group) { id -> allPages { getMembers(id, page = it) } }

    override suspend fun verifyState(): Boolean {
        val scope = group ?: return false
        val lotId = id ?: return false
        return getPurchase(scope, lotId).confirmedByServer(allowMissing = true)
    }

    private fun confirmed() = (lot.value as? ReadState.Data)?.takeIf { it.freshness == Freshness.CURRENT }?.snapshot?.value

    /** Читает оценку для подтвержденного снимка партии */
    suspend fun quote(
        lot: PurchaseLot,
        quantity: Quantity,
    ): Outcome<ConsumptionQuote> {
        val period = lot.currentPeriod ?: return Outcome.Failure(DomainError.Protocol())
        if (confirmed() != lot) return Outcome.Failure(DomainError.VersionConflict(null))
        return preview(lot.groupId, ConsumptionInput(lot.id, period.id, quantity))
    }

    /** Списывает указанное количество из подтвержденного остатка */
    fun consume(
        lot: PurchaseLot,
        raw: String,
        discard: Boolean,
        quote: ConsumptionQuote? = null,
    ) {
        val period = lot.currentPeriod ?: return
        if (confirmed() != lot) return fail(DomainError.VersionConflict(null))
        val quantity = (InputValidation.parseQuantity(raw) as? Outcome.Success)?.value
        if (quantity == null || quantity.value !in 1..period.remainingQuantity.value) {
            fail(DomainError.Validation.create(listOf(FieldIssue("quantity", "RANGE")), ValidationOrigin.LOCAL))
            return
        }
        val action = if (discard) R.string.purchase_discard_short else R.string.purchase_use
        command(UiText(R.string.purchase_stock_action, UiText(action), lot.name, quantity.value, UiText(lot.unit.labelRes()))) {
            if (discard) {
                dispose(lot.groupId, DispositionInput(lot.id, period.id, DispositionAction.Discard(quantity)), it)
            } else {
                consume(lot.groupId, ConsumptionInput(lot.id, period.id, quantity, quote), it)
            }
        }
    }

    /** Отправляет изменение с текущей версией партии */
    fun update(
        lot: PurchaseLot,
        change: PurchaseChange,
    ) {
        if (confirmed() != lot) return fail(DomainError.VersionConflict(null))
        val operation =
            when (change) {
                is PurchaseChange.Metadata -> {
                    UiText(R.string.purchase_edit_summary, lot.name)
                }

                is PurchaseChange.Financial -> {
                    UiText(R.string.purchase_terms_summary, lot.name, change.quantity.value, UiText(lot.unit.labelRes()), change.totalCost)
                }
            }
        command(operation) { update(lot.groupId, lot.id, lot.version, change, it) }
    }

    /** Запрашивает удаление текущей версии покупки */
    fun delete(lot: PurchaseLot) {
        if (confirmed() != lot) return fail(DomainError.VersionConflict(null))
        command(UiText(R.string.purchase_delete_summary, lot.name)) { delete(lot.groupId, lot.id, lot.version, it) }
    }

    /** Предлагает выкуп всего подтвержденного остатка */
    fun propose(
        lot: PurchaseLot,
        raw: String,
        split: SplitSelection,
    ) {
        if (confirmed() != lot) return fail(DomainError.VersionConflict(null))
        val period = lot.currentPeriod ?: return
        val owner = period.ownership as? Ownership.User ?: return
        val price = (InputValidation.parseRubles(raw) as? Outcome.Success)?.value ?: return fail(DomainError.NumericOverflow())
        val proposal = BuyoutProposal(lot.id, period.id, owner.userId, period.remainingQuantity, price, split)
        command(UiText(R.string.purchase_buyout_summary, lot.name, period.remainingQuantity.value, UiText(lot.unit.labelRes()), price)) {
            propose(lot.groupId, proposal, it)
        }
    }
}

/** Проверяет доступ пользователя к потреблению остатка */
internal fun AccountingPeriod.canConsume(user: UserId?): Boolean {
    if (user == null || remainingQuantity.value == 0L) return false
    val owner = ownership as? Ownership.User ?: return true
    return owner.mode != SplitMode.PERSONAL || owner.userId == user
}
