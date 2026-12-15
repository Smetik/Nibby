package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import ru.ngknn.nibby.domain.validation.dateIssue
import ru.ngknn.nibby.domain.validation.quantityIssue
import ru.ngknn.nibby.domain.validation.splitIssue
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Проверяет форму покупки и сохраняет подтвержденную сервером партию */
class AddPurchaseUseCase(
    private val repository: PurchaseRepository,
) {
    /** Проверяет [input] и возвращает партию с подтвержденным периодом и долями */
    suspend operator fun invoke(
        groupId: GroupId,
        input: NewPurchase,
        context: CommandContext,
    ): Outcome<PurchaseLot> {
        val name = input.name.trim()
        val issues =
            listOfNotNull(
                textIssue(name, "name", 1..160),
                quantityIssue(input.quantity),
                dateIssue(input.purchaseDate),
                splitIssue(input.split),
            )
        return validated(issues) { repository.add(groupId, input.copy(name = name), context) }
    }
}
