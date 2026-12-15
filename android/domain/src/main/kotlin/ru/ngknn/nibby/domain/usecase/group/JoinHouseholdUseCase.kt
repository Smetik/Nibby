package ru.ngknn.nibby.domain.usecase.group

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.validation.InputValidation

/** Вступает в группу по коду приглашения */
class JoinHouseholdUseCase(
    private val repository: HouseholdRepository,
) {
    /** Передает проверенный [code] с исходным регистром и возвращает членство */
    suspend operator fun invoke(
        code: String,
        context: CommandContext,
    ): Outcome<Membership> =
        when (val parsed = InputValidation.parseInvitationCode(code)) {
            is Outcome.Success -> repository.join(parsed.value, context)
            is Outcome.Failure -> parsed
            is Outcome.Indeterminate -> parsed
        }
}
