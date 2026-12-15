package ru.ngknn.nibby.domain.usecase.finance

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Передает подтверждение возврата кредитором */
class ConfirmRepaymentUseCase(
    private val repository: LedgerRepository,
) {
    /** Передает подтверждение по версии [target] и возвращает серверные погашения */
    suspend operator fun invoke(
        groupId: GroupId,
        target: DebtDecisionTarget,
        reason: String? = null,
        context: CommandContext,
    ): Outcome<DebtOperationResult> =
        repository.decideDebt(groupId, target, DebtOperationKind.REPAYMENT, RequestDecision.CONFIRM, reason, context)
}
