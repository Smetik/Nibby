package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Запрашивает исключение выбранного участника */
class ExcludeMemberUseCase(
    private val repository: HouseholdRepository,
) {
    /** Передает серверу запрос исключения [target] из [groupId] */
    suspend operator fun invoke(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Unit> = repository.exclude(groupId, target, context)
}
