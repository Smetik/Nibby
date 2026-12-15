package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.DispositionResult
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.validation.quantityIssue
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Выбрасывает количество либо распоряжается всем текущим остатком */
class DisposeRemainingUseCase(
    private val repository: InventoryRepository,
) {
    /** Проверяет параметры [input] и возвращает период из серверного ответа */
    suspend operator fun invoke(
        groupId: GroupId,
        input: DispositionInput,
        context: CommandContext,
    ): Outcome<DispositionResult> {
        val action = input.action
        val issues =
            listOfNotNull(
                (action as? DispositionAction.Discard)?.let { quantityIssue(it.quantity) },
                action.reason?.let { textIssue(it, "reason", 0..500) },
            )
        return validated(issues) { repository.dispose(groupId, input, context) }
    }
}
