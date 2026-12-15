package ru.ngknn.nibby.data.remote

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import ru.ngknn.nibby.data.NetworkFixture
import ru.ngknn.nibby.data.command
import ru.ngknn.nibby.data.success
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.model.finance.DebtDecisionTarget
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.domain.model.finance.DebtTerms
import ru.ngknn.nibby.domain.model.finance.RequestDecision
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.model.history.HistoryKind
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.InventoryFilter
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import java.time.LocalDate
import java.util.UUID

/** Проверяет реальные ответы локального Ktor с отдельной тестовой базой */
internal class LocalKtorTest {
    @Test
    fun loadsAndMapsGroupStockLedgerBuyoutAndHistory() =
        runBlocking {
            assumeTrue(System.getenv("NIBBY_LOCAL_NETWORK_TESTS") == "1")
            val local = "http://127.0.0.1:18089/api/v1/".toHttpUrl()
            val alice = NetworkFixture(local)
            val bob = NetworkFixture(local)
            val tag = UUID.randomUUID().toString().take(12)
            val payer = alice.auth.register(RegisterInput("alice-$tag@example.test", "Alice", "Local-network-123!")).success()
            val member = bob.auth.register(RegisterInput("bob-$tag@example.test", "Bob", "Local-network-456!")).success()
            assertEquals(payer.id.value.toString(), alice.me().success())

            val group =
                alice.groups
                    .create("Groceries $tag", payer.command())
                    .success()
                    .id
            val invite =
                requireNotNull(
                    alice.groups
                        .observeGroup(group)
                        .confirmed()
                        .invitationCode,
                )
            assertEquals(
                member.id,
                bob.groups
                    .join(invite, member.command())
                    .success()
                    .userId,
            )
            bob.groups.selectGroup(group).success()
            assertEquals(ActiveGroup.Selected(group), bob.groups.observeActiveGroup().first())
            assertEquals(
                setOf(
                    payer.id,
                    member.id,
                ),
                alice.groups
                    .observeMembers(group, MembershipState.ACTIVE, PageRequest())
                    .confirmed()
                    .items
                    .map {
                        it.userId
                    }.toSet(),
            )
            assertTrue(
                bob.groups
                    .observeGroups(PageRequest())
                    .confirmed()
                    .items
                    .any { it.id == group },
            )

            val purchase =
                NewPurchase(
                    "Milk",
                    ProductUnit.PCS,
                    Barcode("00123456"),
                    Quantity(3),
                    MoneyMinor(100),
                    LocalDate.now(),
                    payer.id,
                    SplitSelection.ByConsumption,
                )
            val lot = alice.purchases.add(group, purchase, payer.command()).success()
            val updated =
                alice.purchases
                    .update(
                        group,
                        lot.id,
                        lot.version,
                        PurchaseChange.Metadata(barcode = BarcodeChange.Set(null)),
                        payer.command(),
                    ).success()
            assertEquals(null, updated.barcode)
            val period = requireNotNull(updated.currentPeriod)
            val used = ConsumptionInput(lot.id, period.id, Quantity(1))
            val first = bob.consumption.record(group, used, member.command()).success()
            assertEquals(MoneyMinor(33), first.consumption.cost)
            assertEquals(Quantity(2), first.period.remainingQuantity)
            val cancelled =
                bob.consumption
                    .cancel(
                        group,
                        CancelConsumptionInput(first.consumption.id, "Correction"),
                        member.command(),
                    ).success()
            assertEquals(Quantity(3), cancelled.period.remainingQuantity)
            bob.consumption.record(group, used, member.command()).success()
            assertEquals(
                MoneyMinor(33),
                bob.ledger
                    .observeDebts(group, PageRequest())
                    .confirmed()
                    .items
                    .single()
                    .amount,
            )

            val repayment =
                bob.ledger
                    .submit(
                        group,
                        DebtIntent.RecordRepayment,
                        DebtTerms(member.id, payer.id, MoneyMinor(33)),
                        member.command(),
                    ).success()
            val target = DebtDecisionTarget(repayment.operation.id, repayment.operation.kind, repayment.operation.version)
            val decision = alice.ledger.decide(group, target, RequestDecision.CONFIRM, null, payer.command()).success()
            assertEquals(MoneyMinor(0), decision.balance.amount)
            assertEquals(MoneyMinor(33), decision.allocations.single().amount)
            val ledger = bob.ledger.observeDebtDetails(group, payer.id, PageRequest()).confirmed()
            assertTrue(ledger.charges.items.any { it.settlements.isNotEmpty() })
            val remaining =
                alice.inventory
                    .dispose(
                        group,
                        DispositionInput(lot.id, period.id, DispositionAction.GiveToGroup()),
                        payer.command(),
                    ).success()
            assertEquals(Ownership.Group, remaining.period.ownership)
            assertTrue(
                bob.inventory
                    .observeLots(group, InventoryFilter(), PageRequest())
                    .confirmed()
                    .items
                    .any { it.id == lot.id },
            )
            val history =
                bob.history
                    .observeHistory(
                        group,
                        HistoryFilter(lotId = lot.id, actorUserId = member.id),
                        PageRequest(),
                    ).confirmed()
            assertTrue(history.items.any { it.kind == HistoryKind.CANCEL_CONSUMPTION })
            assertTrue(history.items.all { it.actorUserId == member.id })

            val personal =
                alice.purchases
                    .add(
                        group,
                        purchase.copy(name = "Tea", split = SplitSelection.Personal),
                        payer.command(),
                    ).success()
            val source = requireNotNull(personal.currentPeriod)
            val proposal =
                BuyoutProposal(personal.id, source.id, payer.id, source.remainingQuantity, MoneyMinor(80), SplitSelection.Personal)
            val offered = bob.buyouts.propose(group, proposal, member.command()).success()
            val accepted =
                alice.buyouts
                    .act(
                        group,
                        BuyoutTarget(offered.id, offered.version),
                        BuyoutAction.ACCEPT,
                        payer.command(),
                    ).success()
                    .buyout
            val marked =
                bob.buyouts
                    .act(
                        group,
                        BuyoutTarget(accepted.id, accepted.version),
                        BuyoutAction.MARK_PAID,
                        member.command(),
                    ).success()
                    .buyout
            val confirmed =
                alice.buyouts
                    .act(
                        group,
                        BuyoutTarget(marked.id, marked.version),
                        BuyoutAction.CONFIRM_PAYMENT,
                        payer.command(),
                    ).success()
            assertEquals(BuyoutState.COMPLETED, confirmed.buyout.state)
            assertEquals(MoneyMinor(80), requireNotNull(confirmed.transfer).price)
            assertEquals(
                member.id,
                (
                    requireNotNull(
                        bob.inventory
                            .observeLot(group, personal.id)
                            .confirmed()
                            .currentPeriod,
                    ).ownership as Ownership.User
                ).userId,
            )
            assertEquals(
                BuyoutState.COMPLETED,
                bob.buyouts
                    .observeRequest(group, offered.id)
                    .confirmed()
                    .state,
            )
            assertFalse(
                bob.groups
                    .observeExitConditions(group)
                    .confirmed()
                    .canLeave,
            )
            assertEquals(LogoutOutcome.ServerClosed, bob.auth.logout().success())
            assertEquals(LogoutOutcome.ServerClosed, alice.auth.logout().success())
        }

    private suspend fun <T> Flow<ReadState<T>>.confirmed(): T =
        withTimeout(10_000) {
            when (val state = first { it !is ReadState.Loading }) {
                is ReadState.Data -> state.snapshot.value
                else -> error("Expected confirmed data, received $state")
            }
        }
}
