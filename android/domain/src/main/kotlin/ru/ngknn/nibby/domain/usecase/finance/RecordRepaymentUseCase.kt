package ru.ngknn.nibby.domain.usecase.finance

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.repository.LedgerRepository

/** Регистрирует запрос должника о совершенном возврате */
class RecordRepaymentUseCase(
    private val repository: LedgerRepository,
) {
    /** Проверяет условия [terms] и передает запрос от должника из [context] */
    suspend operator fun invoke(
        groupId: GroupId,
        terms: DebtTerms,
        context: CommandContext,
    ): Outcome<DebtOperationResult> = repository.submitDebt(groupId, DebtIntent.RecordRepayment, terms, context)
}
