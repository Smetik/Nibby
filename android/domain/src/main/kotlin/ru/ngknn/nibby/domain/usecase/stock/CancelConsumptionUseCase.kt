package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.CancellationResult
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Отменяет конкретное списание с обязательной причиной */
class CancelConsumptionUseCase(
    private val repository: ConsumptionRepository,
) {
    /** Передает ID и причину из [input] и возвращает сохраненную квитанцию отмены */
    suspend operator fun invoke(
        groupId: GroupId,
        input: CancelConsumptionInput,
        context: CommandContext,
    ): Outcome<CancellationResult> {
        val reason = input.reason.trim()
        return validated(listOfNotNull(textIssue(reason, "reason", 1..500))) {
            repository.cancel(groupId, input.copy(reason = reason), context)
        }
    }
}
