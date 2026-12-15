package ru.ngknn.nibby.domain.repository

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.CancellationResult
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult

/** Серверные команды расхода и отмены конкретного списания */
interface ConsumptionRepository {
    /** Списывает заданное количество в выбранном периоде от имени текущего аккаунта */
    suspend fun record(
        groupId: GroupId,
        input: ConsumptionInput,
        context: CommandContext,
    ): Outcome<ConsumptionResult>

    /** Запрашивает отмену конкретного списания с сохранением причины */
    suspend fun cancel(
        groupId: GroupId,
        input: CancelConsumptionInput,
        context: CommandContext,
    ): Outcome<CancellationResult>
}
