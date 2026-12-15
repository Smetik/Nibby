package ru.ngknn.nibby.domain.usecase.group

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.repository.HouseholdRepository

/** Наблюдает текущую группу для навигации */
class ObserveActiveHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает поток локального выбора, привязанного к сессии */
    operator fun invoke(): Flow<ActiveGroup> = repository.observeActiveGroup()
}
