package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import ru.ngknn.nibby.domain.validation.dateIssue
import ru.ngknn.nibby.domain.validation.issueUnless
import ru.ngknn.nibby.domain.validation.quantityIssue
import ru.ngknn.nibby.domain.validation.splitIssue
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Редактирует метаданные или финансовые условия по прочитанной версии */
class UpdatePurchaseUseCase(
    private val repository: PurchaseRepository,
) {
    /** Проверяет [change] и передает его с исходной версией [expectedVersion] */
    suspend operator fun invoke(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        change: PurchaseChange,
        context: CommandContext,
    ): Outcome<PurchaseLot> =
        when (change) {
            is PurchaseChange.Metadata -> {
                val name = change.name?.trim()
                val issues =
                    listOfNotNull(
                        name?.let { textIssue(it, "name", 1..160) },
                        change.purchaseDate?.let(::dateIssue),
                        issueUnless(
                            name != null || change.purchaseDate != null || change.barcode != BarcodeChange.Keep,
                            "change",
                            "REQUIRED",
                        ),
                    )
                validated(issues) { repository.update(groupId, lotId, expectedVersion, change.copy(name = name), context) }
            }

            is PurchaseChange.Financial -> {
                val issues = listOfNotNull(quantityIssue(change.quantity), splitIssue(change.split))
                validated(issues) { repository.update(groupId, lotId, expectedVersion, change, context) }
            }
        }
}
