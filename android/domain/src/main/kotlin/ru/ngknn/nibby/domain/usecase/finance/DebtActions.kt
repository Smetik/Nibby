package ru.ngknn.nibby.domain.usecase.finance

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.validation.issueUnless
import ru.ngknn.nibby.domain.validation.textIssue
import ru.ngknn.nibby.domain.validation.validated

internal suspend fun LedgerRepository.submitDebt(
    groupId: GroupId,
    intent: DebtIntent,
    terms: DebtTerms,
    context: CommandContext,
): Outcome<DebtOperationResult> {
    val creditorActs = intent == DebtIntent.Forgive
    val actor = if (creditorActs) terms.creditorUserId else terms.debtorUserId
    val actorField = if (creditorActs) "creditorUserId" else "debtorUserId"
    val issues =
        listOfNotNull(
            issueUnless(terms.debtorUserId != terms.creditorUserId, "creditorUserId", "INCONSISTENT"),
            issueUnless(terms.amount.value > 0, "amount", "RANGE"),
            issueUnless(actor == context.accountId, actorField, "INCONSISTENT"),
        )
    return validated(issues) { submit(groupId, intent, terms, context) }
}

internal suspend fun LedgerRepository.decideDebt(
    groupId: GroupId,
    target: DebtDecisionTarget,
    kind: DebtOperationKind,
    decision: RequestDecision,
    reason: String?,
    context: CommandContext,
): Outcome<DebtOperationResult> {
    val normalizedReason = reason?.trim()
    val issues =
        listOfNotNull(
            issueUnless(target.kind == kind, "kind", "INCONSISTENT"),
            normalizedReason?.let { textIssue(it, "reason", 1..500) },
        )
    return validated(issues) { decide(groupId, target, decision, normalizedReason, context) }
}
