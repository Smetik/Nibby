package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Переключает локальный выбор при наличии доступа к группе */
class SwitchHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Сохраняет выбор [groupId] при подтвержденном членстве */
    suspend operator fun invoke(groupId: GroupId): Outcome<Unit> = repository.selectGroup(groupId)
}
