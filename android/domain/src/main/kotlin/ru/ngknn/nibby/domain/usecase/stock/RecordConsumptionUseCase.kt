package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.validation.quantityIssue
import ru.ngknn.nibby.domain.validation.validated

/** Списывает положительное количество в указанном периоде */
class RecordConsumptionUseCase(
    private val repository: ConsumptionRepository,
) {
    /** Передает [input] с периодом партии и возвращает сохраненные стоимость и начисления */
    suspend operator fun invoke(
        groupId: GroupId,
        input: ConsumptionInput,
        context: CommandContext,
    ): Outcome<ConsumptionResult> = validated(listOfNotNull(quantityIssue(input.quantity))) { repository.record(groupId, input, context) }
}
