package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.repository.PurchaseRepository

/** Удаляет партию при соблюдении серверных условий */
class DeletePurchaseUseCase(
    private val repository: PurchaseRepository,
) {
    /** Передает удаление [lotId] с прочитанной версией [expectedVersion] */
    suspend operator fun invoke(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        context: CommandContext,
    ): Outcome<Unit> = repository.delete(groupId, lotId, expectedVersion, context)
}
