package ru.ngknn.nibby.domain.model.finance

import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.immutableList
import java.time.Instant

/** Вид долговой операции */
enum class DebtOperationKind { REPAYMENT, FORGIVENESS }

/** Серверный статус возврата или прощения */
enum class DebtOperationState { PENDING, CONFIRMED, REJECTED, STALE, CANCELLED }

/** Запрос возврата или прощения с версией для следующего действия */
@ConsistentCopyVisibility
data class DebtOperation private constructor(
    val id: DebtOperationId,
    val groupId: GroupId,
    val kind: DebtOperationKind,
    val debtorUserId: UserId,
    val creditorUserId: UserId,
    val initiatorUserId: UserId,
    val amount: MoneyMinor,
    val state: DebtOperationState,
    val version: ResourceVersion,
    val createdAt: Instant,
    val resolvedAt: Instant?,
) {
    /** Фабрика проверенного снимка запроса */
    companion object {
        /** Проверяет стороны, сумму и состояние запроса */
        fun create(
            id: DebtOperationId,
            groupId: GroupId,
            kind: DebtOperationKind,
            debtorUserId: UserId,
            creditorUserId: UserId,
            initiatorUserId: UserId,
            amount: MoneyMinor,
            state: DebtOperationState,
            version: ResourceVersion,
            createdAt: Instant,
            resolvedAt: Instant?,
        ): DebtOperation {
            require(debtorUserId != creditorUserId && amount.value > 0)
            require(initiatorUserId == debtorUserId || initiatorUserId == creditorUserId)
            require(state != DebtOperationState.STALE || kind == DebtOperationKind.FORGIVENESS)
            require((state == DebtOperationState.PENDING) == (resolvedAt == null))
            require(resolvedAt == null || resolvedAt >= createdAt)
            return DebtOperation(
                id,
                groupId,
                kind,
                debtorUserId,
                creditorUserId,
                initiatorUserId,
                amount,
                state,
                version,
                createdAt,
                resolvedAt,
            )
        }
    }
}

/** Подтвержденные сервером операция, распределения и баланс с единым временем снимка */
@ConsistentCopyVisibility
data class DebtOperationResult private constructor(
    val operation: DebtOperation,
    val allocations: List<SettlementAllocation>,
    val balance: DebtPair,
    val asOf: Instant,
) {
    /** Фабрика снимка результата */
    companion object {
        /** Привязывает распределения к подтвержденной операции и проверяет стороны баланса */
        fun create(
            operation: DebtOperation,
            allocations: List<SettlementAllocation>,
            balance: DebtPair,
            asOf: Instant,
        ): DebtOperationResult {
            val snapshot = immutableList(allocations)
            require((operation.state == DebtOperationState.CONFIRMED) == snapshot.isNotEmpty())
            require(snapshot.all { it.debtOperationId == operation.id })
            require(
                (balance.firstUserId == operation.debtorUserId && balance.secondUserId == operation.creditorUserId) ||
                    (balance.firstUserId == operation.creditorUserId && balance.secondUserId == operation.debtorUserId),
            )
            return DebtOperationResult(operation, snapshot, balance, asOf)
        }
    }
}

/** Условия суммы между должником и кредитором */
data class DebtTerms(
    val debtorUserId: UserId,
    val creditorUserId: UserId,
    val amount: MoneyMinor,
)

/** Намерение определяет вид операции и необходимую сторону */
enum class DebtIntent { RecordRepayment, RequestForgiveness, Forgive }

/** Запрос и его версия для решения */
data class DebtDecisionTarget(
    val id: DebtOperationId,
    val kind: DebtOperationKind,
    val expectedVersion: ResourceVersion,
)

/** Решение кредитора по запросу */
enum class RequestDecision { CONFIRM, REJECT }

/** Фильтр списка долговых запросов */
data class DebtRequestFilter(
    val otherUserId: UserId? = null,
    val kind: DebtOperationKind? = null,
    val state: DebtOperationState? = null,
)
