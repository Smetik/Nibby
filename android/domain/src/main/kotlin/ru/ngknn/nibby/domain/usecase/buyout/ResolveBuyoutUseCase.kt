package ru.ngknn.nibby.domain.usecase.buyout

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.model.buyout.ProposalDecision
import ru.ngknn.nibby.domain.repository.BuyoutRepository

/** Принимает или отклоняет предложение выкупа */
class ResolveBuyoutUseCase(
    private val repository: BuyoutRepository,
) {
    /** Передает [decision] продавца с прочитанной версией [target] */
    suspend operator fun invoke(
        groupId: GroupId,
        target: BuyoutTarget,
        decision: ProposalDecision,
        context: CommandContext,
    ): Outcome<BuyoutResult> {
        val action =
            when (decision) {
                ProposalDecision.ACCEPT -> BuyoutAction.ACCEPT
                ProposalDecision.REJECT -> BuyoutAction.REJECT
            }
        return repository.act(groupId, target, action, context)
    }
}
