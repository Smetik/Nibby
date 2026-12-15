package ru.ngknn.nibby.domain.usecase.finance

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Передает решение кредитора по прощению долга */
class ResolveForgivenessUseCase(
    private val repository: LedgerRepository,
) {
    /** Передает [decision] кредитора по прочитанной версии [target] */
    suspend operator fun invoke(
        groupId: GroupId,
        target: DebtDecisionTarget,
        decision: RequestDecision,
        reason: String? = null,
        context: CommandContext,
    ): Outcome<DebtOperationResult> = repository.decideDebt(groupId, target, DebtOperationKind.FORGIVENESS, decision, reason, context)
}
