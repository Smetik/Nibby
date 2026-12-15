package ru.ngknn.nibby.domain.usecase.finance

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Передает отказ кредитора принять возврат */
class RejectRepaymentUseCase(
    private val repository: LedgerRepository,
) {
    /** Передает отказ по версии [target] и возвращает серверное состояние запроса */
    suspend operator fun invoke(
        groupId: GroupId,
        target: DebtDecisionTarget,
        reason: String? = null,
        context: CommandContext,
    ): Outcome<DebtOperationResult> =
        repository.decideDebt(groupId, target, DebtOperationKind.REPAYMENT, RequestDecision.REJECT, reason, context)
}
