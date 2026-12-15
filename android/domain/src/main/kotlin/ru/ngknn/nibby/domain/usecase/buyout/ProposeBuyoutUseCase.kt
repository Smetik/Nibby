package ru.ngknn.nibby.domain.usecase.buyout

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.validation.quantityIssue
import ru.ngknn.nibby.domain.validation.splitIssue
import ru.ngknn.nibby.domain.validation.validated

/** Проверяет условия предложения на весь показанный остаток */
class ProposeBuyoutUseCase(
    private val repository: BuyoutRepository,
) {
    /** Проверяет количество и участников EQUAL из [input] перед отправкой предложения */
    suspend operator fun invoke(
        groupId: GroupId,
        input: BuyoutProposal,
        context: CommandContext,
    ): Outcome<Buyout> {
        val issues =
            listOfNotNull(
                quantityIssue(input.expectedRemainingQuantity, "expectedRemainingQuantity"),
                splitIssue(input.newSplit),
            )
        return validated(issues) { repository.propose(groupId, input, context) }
    }
}
