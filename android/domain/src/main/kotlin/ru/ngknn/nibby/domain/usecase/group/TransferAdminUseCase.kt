package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Передает роль администратора выбранному участнику */
class TransferAdminUseCase(
    private val repository: HouseholdRepository,
) {
    /** Передает роль [target] и возвращает снимок роли текущего участника */
    suspend operator fun invoke(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Group> = repository.transferAdmin(groupId, target, context)
}
