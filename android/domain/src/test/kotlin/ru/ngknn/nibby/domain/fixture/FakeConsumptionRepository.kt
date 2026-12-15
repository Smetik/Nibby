package ru.ngknn.nibby.domain.fixture

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.CancellationResult
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult
import ru.ngknn.nibby.domain.repository.ConsumptionRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeConsumptionRepository : ConsumptionRepository {
    val calls = Calls()
    var recordResult: Outcome<ConsumptionResult> = Outcome.Failure(DomainError.Offline)
    var cancelResult: Outcome<CancellationResult> = Outcome.Failure(DomainError.Offline)

    override suspend fun record(
        groupId: GroupId,
        input: ConsumptionInput,
        context: CommandContext,
    ): Outcome<ConsumptionResult> {
        calls.record("record", groupId, input, context)
        return recordResult
    }

    override suspend fun cancel(
        groupId: GroupId,
        input: CancelConsumptionInput,
        context: CommandContext,
    ): Outcome<CancellationResult> {
        calls.record("cancel", groupId, input, context)
        return cancelResult
    }
}
