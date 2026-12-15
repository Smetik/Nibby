package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Запрашивает выход текущего участника */
class LeaveHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает результат выхода, включая причины серверных блокировок */
    suspend operator fun invoke(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> = repository.leave(groupId, context)
}
