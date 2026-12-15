package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

/** Создает группу с нормализованным названием */
class CreateHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Передает проверенное [name] и возвращает серверный снимок созданной группы */
    suspend operator fun invoke(
        name: String,
        context: CommandContext,
    ): Outcome<Group> {
        val normalizedName = name.trim()
        return validated(listOfNotNull(textIssue(normalizedName, "name", 1..100))) {
            repository.create(normalizedName, context)
        }
    }
}
