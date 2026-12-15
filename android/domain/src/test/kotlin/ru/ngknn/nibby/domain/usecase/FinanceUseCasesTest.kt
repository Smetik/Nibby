package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeLedgerRepository
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.allocation
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.balance
import ru.ngknn.nibby.domain.fixture.buyerContext
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.charge
import ru.ngknn.nibby.domain.fixture.chargeId
import ru.ngknn.nibby.domain.fixture.creditorContext
import ru.ngknn.nibby.domain.fixture.current
import ru.ngknn.nibby.domain.fixture.date
import ru.ngknn.nibby.domain.fixture.debtResult
import ru.ngknn.nibby.domain.fixture.former
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.operation
import ru.ngknn.nibby.domain.fixture.operationId
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.pageRequest
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.fixture.version
import ru.ngknn.nibby.domain.fixture.zero
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.ConflictFacts
import ru.ngknn.nibby.domain.model.ConflictState
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.RemoteProblem
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.finance.ChargeDetail
import ru.ngknn.nibby.domain.model.finance.ChargeSource
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtDetails
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtOffset
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.DebtRequestFilter
import ru.ngknn.nibby.domain.model.finance.DebtSettlement
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.Offset
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.usecase.finance.ConfirmRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.ForgiveDebtUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtsUseCase
import ru.ngknn.nibby.domain.usecase.finance.RecordRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RejectRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RequestForgivenessUseCase
import ru.ngknn.nibby.domain.usecase.finance.ResolveForgivenessUseCase

/** Проверяет чтения долга, его погашение и передачу решений серверу */
class FinanceUseCasesTest {
    private val ledger = FakeLedgerRepository()
    private val terms = DebtTerms(actor, other, MoneyMinor(25))
    private val repayment = DebtDecisionTarget(operationId, DebtOperationKind.REPAYMENT, version)
    private val forgiveness = repayment.copy(kind = DebtOperationKind.FORGIVENESS)

    /** Суммы пар и их порядок приходят из подтвержденной страницы */
    @Test
    fun observesServerBalances() =
        runTest {
            val second = DebtPair.create(actor, former, former, actor, MoneyMinor(62))
            val page = page(listOf(balance(), second), 6)
            ledger.debtsFlow = reading(page)
            assertEquals(current(page), GetDebtsUseCase(ledger)(groupId, pageRequest).first())
            assertEquals(call("observeDebts", groupId, pageRequest), ledger.calls.all.single())
        }

    /** Детализация сохраняет баланс всей пары, частичное погашение и отмененный зачет */
    @Test
    fun observesDebtDetailsWithFullBalanceAndPartialPage() =
        runTest {
            val counterCharge = charge(ChargeId(id(50)), debtor = other, creditor = actor)
            val offset = Offset(OffsetId(id(51)), chargeId, counterCharge.id, MoneyMinor(5), 13, HistoryEventId(id(52)))
            val source = ChargeSource(lotId, "Йогурт", date, SplitMode.BY_CONSUMPTION)
            val details =
                ChargeDetail.create(
                    charge(settled = 25, outstanding = 8),
                    source,
                    listOf(DebtSettlement(allocation, operation(state = DebtOperationState.CONFIRMED))),
                    listOf(DebtOffset(offset, counterCharge, source)),
                )
            val snapshot = DebtDetails(balance(101), page(listOf(details), 6))
            ledger.debtDetailsFlow = reading(snapshot)
            assertEquals(current(snapshot), GetDebtDetailsUseCase(ledger)(groupId, other, pageRequest).first())
            assertEquals(call("observeDebtDetails", groupId, other, pageRequest), ledger.calls.all.single())
        }

    /** Список передает фильтры, стороны и порядок долговых запросов */
    @Test
    fun observesFilteredDebtRequests() =
        runTest {
            val filter = DebtRequestFilter(other, DebtOperationKind.FORGIVENESS, DebtOperationState.PENDING)
            val outgoing = operation(DebtOperationKind.FORGIVENESS)
            val incoming =
                DebtOperation.create(
                    DebtOperationId(id(53)),
                    groupId,
                    DebtOperationKind.FORGIVENESS,
                    other,
                    actor,
                    other,
                    MoneyMinor(15),
                    DebtOperationState.PENDING,
                    version,
                    now,
                    null,
                )
            val snapshot = page(listOf(outgoing, incoming), 6)
            ledger.requestsFlow = reading(snapshot)
            assertEquals(current(snapshot), GetDebtRequestsUseCase(ledger)(groupId, filter, pageRequest).first())
            assertEquals(call("observeRequests", groupId, filter, pageRequest), ledger.calls.all.single())
        }

    /** У ожидающего запроса нет распределений, подтвержденный содержит серверные ссылки */
    @Test
    fun observesDebtRequestWithAllocationOnlyAfterConfirmation() =
        runTest {
            val pending = debtResult()
            val confirmed = debtResult(operation(state = DebtOperationState.CONFIRMED), balance(75))
            ledger.requestFlow = flowOf(current(pending), current(confirmed))
            assertEquals(
                listOf(current(pending), current(confirmed)),
                GetDebtRequestDetailsUseCase(ledger)(groupId, operationId).toList(),
            )
            assertEquals(call("observeRequest", groupId, operationId), ledger.calls.all.single())
        }

    /** Сообщение о возврате оставляет ожидающий запрос и серверный долг */
    @Test
    fun recordsRepaymentWithDebtorIntentAndUnchangedBalance() =
        runTest {
            val record = RecordRepaymentUseCase(ledger)
            val pending = Outcome.Success(debtResult())
            val changed = Outcome.Failure(DomainError.DebtChanged(ConflictFacts(actor.value, currentDebt = MoneyMinor(10))))
            for (result in listOf(pending, changed)) {
                ledger.submitResult = result
                assertSame(result, record(groupId, terms, buyerContext))
            }
            assertValidation(record(groupId, terms, creditorContext), "debtorUserId")
            assertEquals(List(2) { call("submit", groupId, DebtIntent.RecordRepayment, terms, buyerContext) }, ledger.calls.all)
        }

    /** Подтверждение сохраняет распределения и обнаруженный сервером отказ */
    @Test
    fun confirmsRepaymentAndPreservesRejectedConflict() =
        runTest {
            val confirm = ConfirmRepaymentUseCase(ledger)
            val confirmed = Outcome.Success(debtResult(operation(state = DebtOperationState.CONFIRMED), balance(75)))
            val conflict =
                Outcome.Failure(
                    DomainError.DebtChanged(
                        ConflictFacts(
                            operationId.value,
                            ConflictState.Debt(DebtOperationState.REJECTED),
                            currentVersion = ResourceVersion(8),
                            currentDebt = MoneyMinor(10),
                        ),
                        RemoteProblem("DEBT_CHANGED", id(54)),
                    ),
                )
            for (result in listOf(confirmed, conflict)) {
                ledger.decideResult = result
                assertSame(result, confirm(groupId, repayment, " Получено ", creditorContext))
            }
            assertEquals(
                List(2) { call("decide", groupId, repayment, RequestDecision.CONFIRM, "Получено", creditorContext) },
                ledger.calls.all,
            )
        }

    /** Отказ возврата адресует конкретный запрос и проверяет его вид и причину */
    @Test
    fun rejectsRepaymentWithExactTarget() =
        runTest {
            val reject = RejectRepaymentUseCase(ledger)
            val result = Outcome.Success(debtResult(operation(state = DebtOperationState.REJECTED)))
            ledger.decideResult = result
            assertSame(result, reject(groupId, repayment, context = creditorContext))
            assertValidation(reject(groupId, forgiveness, "  ", creditorContext), "kind", "reason")
            assertEquals(call("decide", groupId, repayment, RequestDecision.REJECT, null, creditorContext), ledger.calls.all.single())
        }

    /** Просьба прощения проверяет стороны и положительную сумму */
    @Test
    fun requestsForgivenessWithoutLocalSettlement() =
        runTest {
            val request = RequestForgivenessUseCase(ledger)
            ledger.submitResult = Outcome.Success(debtResult(operation(DebtOperationKind.FORGIVENESS)))
            assertSame(ledger.submitResult, request(groupId, terms, buyerContext))
            assertValidation(request(groupId, terms.copy(creditorUserId = actor, amount = zero), buyerContext), "creditorUserId", "amount")
            assertEquals(call("submit", groupId, DebtIntent.RequestForgiveness, terms, buyerContext), ledger.calls.all.single())
        }

    /** Решение о прощении сохраняет версию и отличает устаревание от отказа возврата */
    @Test
    fun resolvesForgivenessInBothDirectionsAndPreservesStaleState() =
        runTest {
            val resolve = ResolveForgivenessUseCase(ledger)
            val stale =
                Outcome.Failure(
                    DomainError.DebtChanged(
                        ConflictFacts(
                            operationId.value,
                            ConflictState.Debt(DebtOperationState.STALE),
                            currentVersion = ResourceVersion(8),
                            currentDebt = zero,
                        ),
                    ),
                )
            ledger.decideResult = stale
            assertSame(stale, resolve(groupId, forgiveness, RequestDecision.CONFIRM, context = creditorContext))
            val denied = Outcome.Success(debtResult(operation(DebtOperationKind.FORGIVENESS, DebtOperationState.REJECTED)))
            ledger.decideResult = denied
            assertSame(denied, resolve(groupId, forgiveness, RequestDecision.REJECT, " Отказ ", creditorContext))
            assertEquals(
                listOf(
                    call("decide", groupId, forgiveness, RequestDecision.CONFIRM, null, creditorContext),
                    call("decide", groupId, forgiveness, RequestDecision.REJECT, "Отказ", creditorContext),
                ),
                ledger.calls.all,
            )
        }

    /** Прощение по инициативе кредитора передает его намерение и подтвержденные связи */
    @Test
    fun forgivesFromCreditorAccount() =
        runTest {
            val forgive = ForgiveDebtUseCase(ledger)
            val confirmed = debtResult(operation(DebtOperationKind.FORGIVENESS, DebtOperationState.CONFIRMED, other), balance(75))
            ledger.submitResult = Outcome.Success(confirmed)
            assertSame(ledger.submitResult, forgive(groupId, terms, creditorContext))
            assertValidation(forgive(groupId, terms, buyerContext), "creditorUserId")
            assertEquals(call("submit", groupId, DebtIntent.Forgive, terms, creditorContext), ledger.calls.all.single())
        }
}
