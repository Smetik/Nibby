package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeBuyoutRepository
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.buyerContext
import ru.ngknn.nibby.domain.fixture.buyout
import ru.ngknn.nibby.domain.fixture.buyoutId
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.creditorContext
import ru.ngknn.nibby.domain.fixture.current
import ru.ngknn.nibby.domain.fixture.equalSelection
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.nextPeriodId
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.one
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.pageRequest
import ru.ngknn.nibby.domain.fixture.period
import ru.ngknn.nibby.domain.fixture.periodId
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.fixture.transferId
import ru.ngknn.nibby.domain.fixture.version
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.ConflictFacts
import ru.ngknn.nibby.domain.model.ConflictState
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.model.buyout.BuyoutTransferDetails
import ru.ngknn.nibby.domain.model.buyout.ProposalDecision
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PeriodState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.TransferLink
import ru.ngknn.nibby.domain.usecase.buyout.ConfirmBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutRequestsUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.MarkBuyoutPaidUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ProposeBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.RejectBuyoutPaymentUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ResolveBuyoutUseCase

/** Проверяет условия выкупа, действия сторон и сохраненные данные передачи */
class BuyoutUseCasesTest {
    private val repository = FakeBuyoutRepository()
    private val target = BuyoutTarget(buyoutId, version)

    /** Список предлагает серверный порядок, статусы и версию для действия */
    @Test
    fun observesBuyoutRequestsWithVersionsAndOffset() =
        runTest {
            val snapshot = page(listOf(buyout(), buyout(BuyoutState.ACCEPTED, requestId = BuyoutId(id(54)))), 6)
            repository.requestsFlow = reading(snapshot)
            assertEquals(current(snapshot), GetBuyoutRequestsUseCase(repository)(groupId, pageRequest).first())
            assertEquals(call("observeRequests", groupId, pageRequest), repository.calls.all.single())
        }

    /** Карточка сохраняет ссылку передачи только после завершения */
    @Test
    fun observesBuyoutWithTransferOnlyAfterCompletion() =
        runTest {
            val rejected = current(buyout(BuyoutState.PAYMENT_REJECTED))
            val completed = current(buyout(BuyoutState.COMPLETED))
            repository.requestFlow = flowOf(rejected, completed)
            assertEquals(listOf(rejected, completed), GetBuyoutUseCase(repository)(groupId, buyoutId).toList())
            assertEquals(call("observeRequest", groupId, buyoutId), repository.calls.all.single())
        }

    /** Предложение сохраняет согласованный полный остаток, режим и участников */
    @Test
    fun proposesAllModesAndPreservesStaleTerms() =
        runTest {
            val propose = ProposeBuyoutUseCase(repository)
            val proposal = BuyoutProposal(lotId, periodId, other, Quantity(3), MoneyMinor(90), equalSelection)
            val requested =
                listOf(SplitSelection.Personal, equalSelection, SplitSelection.ByConsumption)
                    .map { proposal.copy(newSplit = it) }
            for (input in requested) {
                val result = Outcome.Success(buyout(split = input.newSplit))
                repository.proposeResult = result
                assertSame(result, propose(groupId, input, buyerContext))
            }

            assertValidation(
                propose(
                    groupId,
                    proposal.copy(expectedRemainingQuantity = Quantity(0), newSplit = SplitSelection.Equal.create(emptyList())),
                    buyerContext,
                ),
                "expectedRemainingQuantity",
                "participantUserIds",
            )
            val stale =
                Outcome.Failure(
                    DomainError.StaleRequest(
                        ConflictFacts(periodId.value, ConflictState.Period(PeriodState.ACTIVE), currentQuantity = one),
                    ),
                )
            repository.proposeResult = stale
            assertSame(stale, propose(groupId, proposal, buyerContext))
            assertEquals((requested + proposal).map { call("propose", groupId, it, buyerContext) }, repository.calls.all)
        }

    /** Принятие и отказ передаются как разные действия с одной прочитанной версией */
    @Test
    fun resolvesProposalWithAcceptOrReject() =
        runTest {
            val resolve = ResolveBuyoutUseCase(repository)
            val accepted = Outcome.Success(BuyoutResult(buyout(BuyoutState.ACCEPTED), null, null, now))
            val rejected = Outcome.Success(BuyoutResult(buyout(BuyoutState.REJECTED), null, null, now))
            repository.actResult = accepted
            assertSame(accepted, resolve(groupId, target, ProposalDecision.ACCEPT, creditorContext))
            repository.actResult = rejected
            assertSame(rejected, resolve(groupId, target, ProposalDecision.REJECT, creditorContext))
            assertEquals(
                listOf(
                    call("act", groupId, target, BuyoutAction.ACCEPT, creditorContext),
                    call("act", groupId, target, BuyoutAction.REJECT, creditorContext),
                ),
                repository.calls.all,
            )
        }

    /** Отметка оплаты допустима повторно после отклонения оплаты сервером */
    @Test
    fun marksPaymentAgainAfterPaymentRejection() =
        runTest {
            val marked = Outcome.Success(BuyoutResult(buyout(BuyoutState.PAYMENT_MARKED), null, null, now))
            repository.actResult = marked
            val remark = BuyoutTarget(buyoutId, ResourceVersion(9))
            val mark = MarkBuyoutPaidUseCase(repository)

            assertSame(marked, mark(groupId, target, buyerContext))
            assertSame(marked, mark(groupId, remark, buyerContext))
            assertEquals(
                listOf(
                    call("act", groupId, target, BuyoutAction.MARK_PAID, buyerContext),
                    call("act", groupId, remark, BuyoutAction.MARK_PAID, buyerContext),
                ),
                repository.calls.all,
            )
        }

    /** Отказ подтвердить оплату возвращает статус без передачи */
    @Test
    fun rejectsBuyoutPaymentWithoutChangingInventory() =
        runTest {
            val rejected = Outcome.Success(BuyoutResult(buyout(BuyoutState.PAYMENT_REJECTED), null, null, now))
            repository.actResult = rejected
            assertSame(rejected, RejectBuyoutPaymentUseCase(repository)(groupId, target, creditorContext))
            assertEquals(call("act", groupId, target, BuyoutAction.REJECT_PAYMENT, creditorContext), repository.calls.all.single())
        }

    /** Завершение сохраняет стоимость старого периода, цену перехода и исходную квитанцию при повторе */
    @Test
    fun confirmsBuyoutWithSeparatePriceAndOldCost() =
        runTest {
            val confirm = ConfirmBuyoutUseCase(repository)
            val newPeriod =
                period(
                    id = nextPeriodId,
                    ownership = Ownership.User.create(actor, SplitMode.PERSONAL),
                    baseCost = 90,
                )
            val transfer =
                BuyoutTransferDetails(
                    TransferLink(transferId, periodId, nextPeriodId),
                    buyoutId,
                    Quantity(3),
                    MoneyMinor(100),
                    MoneyMinor(90),
                    now,
                )
            val completed = Outcome.Success(BuyoutResult(buyout(BuyoutState.COMPLETED, SplitSelection.Personal), transfer, newPeriod, now))
            val indeterminate = Outcome.Indeterminate(DomainError.Protocol())
            val stale =
                Outcome.Failure(
                    DomainError.StaleRequest(
                        ConflictFacts(buyoutId.value, ConflictState.Buyout(BuyoutState.STALE), currentVersion = ResourceVersion(8)),
                    ),
                )
            for (result in listOf(indeterminate, completed, completed, stale)) {
                repository.actResult = result
                assertSame(result, confirm(groupId, target, creditorContext))
            }
            assertEquals(List(4) { call("act", groupId, target, BuyoutAction.CONFIRM_PAYMENT, creditorContext) }, repository.calls.all)
        }
}
