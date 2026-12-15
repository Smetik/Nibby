package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Запрашивает у сервера обновление кода приглашения */
class RefreshInvitationCodeUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает обновленный код, если сервер подтвердил права администратора */
    suspend operator fun invoke(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<InvitationCode> = repository.rotateInvitation(groupId, context)
}
