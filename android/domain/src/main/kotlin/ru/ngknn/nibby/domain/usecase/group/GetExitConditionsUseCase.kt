package ru.ngknn.nibby.domain.usecase.group

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Наблюдает серверные условия выхода */
class GetExitConditionsUseCase(
    private val repository: HouseholdRepository,
) {
    /** Запрашивает актуальные условия выхода текущего участника из [groupId] */
    operator fun invoke(groupId: GroupId): Flow<ReadState<ExitConditions>> = repository.observeExitConditions(groupId)
}
