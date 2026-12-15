package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Запрашивает удаление группы */
class DeleteHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает результат удаления [groupId], включая причины серверных блокировок */
    suspend operator fun invoke(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> = repository.delete(groupId, context)
}
