package ru.ngknn.nibby.domain.usecase.group

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Наблюдает сводку группы и доступный администратору код */
class GetHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает поток сводки [groupId] с кодом приглашения при подтвержденной роли администратора */
    operator fun invoke(groupId: GroupId): Flow<ReadState<GroupDetails>> = repository.observeGroup(groupId)
}
