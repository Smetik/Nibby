package ru.ngknn.nibby.presentation.stock

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.stock.AddPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.domain.validation.InputValidation
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.flow.allPages
import ru.ngknn.nibby.presentation.flow.confirmedByServer
import ru.ngknn.nibby.presentation.flow.labelRes
import ru.ngknn.nibby.presentation.navigation.AddPurchase
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import java.time.LocalDate
import javax.inject.Inject

internal data class PurchaseDraft(
    val name: String = "",
    val barcode: String = "",
    val unit: ProductUnit? = null,
    val quantity: String = "",
    val price: String = "",
    val date: String = LocalDate.now().toString(),
    val payer: UserId? = null,
    val mode: SplitMode? = null,
    val participants: Set<UserId> = emptySet(),
)

internal data class PurchaseValidation(
    val input: NewPurchase?,
    val errors: Map<String, Int>,
)

/** Проверяет поля и формирует параметры покупки */
internal fun PurchaseDraft.validate(
    active: Set<UserId>,
    account: UserId?,
): PurchaseValidation {
    val errors = mutableMapOf<String, Int>()
    val amount = (InputValidation.parseQuantity(quantity) as? Outcome.Success)?.value?.takeIf { it.value > 0 }
    val cost = (InputValidation.parseRubles(price) as? Outcome.Success)?.value
    val purchaseDate = (InputValidation.parsePurchaseDate(date) as? Outcome.Success)?.value
    val code = if (barcode.isBlank()) null else (InputValidation.parseBarcode(barcode) as? Outcome.Success)?.value
    val payerId = (payer ?: account)?.takeIf { it in active }
    val cleanName = name.trim()
    if (cleanName.isEmpty() || cleanName.codePointCount(0, cleanName.length) > 160 || '\u0000' in cleanName) {
        errors["name"] = R.string.purchase_name_error
    }
    if (unit == null) errors["unit"] = R.string.purchase_unit_error
    if (amount == null) errors["quantity"] = R.string.purchase_qty_error
    if (cost == null) errors["price"] = R.string.purchase_price_error
    if (purchaseDate == null) errors["date"] = R.string.purchase_date_error
    if (barcode.isNotBlank() && code == null) errors["barcode"] = R.string.barcode_validation
    if (payerId == null) errors["payer"] = R.string.purchase_payer_error
    val split =
        when (mode) {
            SplitMode.PERSONAL -> {
                SplitSelection.Personal
            }

            SplitMode.BY_CONSUMPTION -> {
                SplitSelection.ByConsumption
            }

            SplitMode.EQUAL -> {
                val selection = participants.filter { it in active }
                if (selection.isEmpty() || selection.size != participants.size) errors["mode"] = R.string.purchase_participants_error
                SplitSelection.Equal.create(selection)
            }

            null -> {
                errors["mode"] = R.string.purchase_split_error
                null
            }
        }
    val input =
        if (errors.isEmpty()) {
            NewPurchase(
                cleanName,
                requireNotNull(unit),
                code,
                requireNotNull(amount),
                requireNotNull(cost),
                requireNotNull(purchaseDate),
                requireNotNull(payerId),
                requireNotNull(split),
            )
        } else {
            null
        }
    return PurchaseValidation(input, errors)
}

/** Хранит черновик покупки и отправляет проверенные данные */
@HiltViewModel
internal class NewPurchaseViewModel(
    route: AddPurchase,
    saved: SavedStateHandle,
    session: ObserveSessionUseCase,
    getMembers: GetMembersUseCase,
    private val inventory: GetInventoryUseCase,
    private val add: AddPurchaseUseCase,
) : ActionViewModel(session, saved) {
    @Inject
    constructor(
        saved: SavedStateHandle,
        session: ObserveSessionUseCase,
        getMembers: GetMembersUseCase,
        inventory: GetInventoryUseCase,
        add: AddPurchaseUseCase,
    ) : this(saved.toRoute<AddPurchase>(), saved, session, getMembers, inventory, add)

    private val group = route.groupId.groupIdOrNull()
    val members = watch(group) { id -> allPages { getMembers(id, page = it) } }
    private val draftState = MutableStateFlow(PurchaseDraft(name = route.suggestedName.orEmpty(), barcode = route.barcode.orEmpty()))
    val draft = draftState.asStateFlow()
    private val fieldErrors = MutableStateFlow<Map<String, Int>>(emptyMap())
    val errors = fieldErrors.asStateFlow()

    override suspend fun verifyState() = group?.let { inventory.available(it).confirmedByServer() } == true

    /** Меняет черновик, пока команда допускает редактирование */
    fun edit(change: (PurchaseDraft) -> PurchaseDraft) {
        if (!canEdit) return
        draftState.update(change)
        fieldErrors.value = emptyMap()
        clearResult()
    }

    /** Проверяет черновик по актуальному составу группы и отправляет покупку */
    fun save() {
        if (!canEdit) return
        val id = group ?: return
        val current = members.value as? ReadState.Data ?: return
        if (current.freshness != Freshness.CURRENT) return
        val validation =
            draft.value.validate(
                current.snapshot.value
                    .map { it.userId }
                    .toSet(),
                user.value?.id,
            )
        fieldErrors.value = validation.errors
        val input = validation.input ?: return
        command(UiText(R.string.purchase_add_summary, input.name, input.quantity.value, UiText(input.unit.labelRes()), input.totalCost)) {
            add(id, input, it)
        }
    }
}
