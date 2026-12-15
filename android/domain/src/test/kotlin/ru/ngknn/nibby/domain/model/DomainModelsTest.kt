package ru.ngknn.nibby.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.adminGroup
import ru.ngknn.nibby.domain.fixture.allocation
import ru.ngknn.nibby.domain.fixture.balance
import ru.ngknn.nibby.domain.fixture.buyout
import ru.ngknn.nibby.domain.fixture.cancellationId
import ru.ngknn.nibby.domain.fixture.charge
import ru.ngknn.nibby.domain.fixture.consumptionId
import ru.ngknn.nibby.domain.fixture.debtResult
import ru.ngknn.nibby.domain.fixture.equal
import ru.ngknn.nibby.domain.fixture.former
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.invite
import ru.ngknn.nibby.domain.fixture.later
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.member
import ru.ngknn.nibby.domain.fixture.memberGroup
import ru.ngknn.nibby.domain.fixture.nextPeriodId
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.one
import ru.ngknn.nibby.domain.fixture.operation
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.period
import ru.ngknn.nibby.domain.fixture.periodId
import ru.ngknn.nibby.domain.fixture.purchase
import ru.ngknn.nibby.domain.fixture.shares
import ru.ngknn.nibby.domain.fixture.transferId
import ru.ngknn.nibby.domain.fixture.zero
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.InventoryBlocker
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult
import ru.ngknn.nibby.domain.model.stock.DispositionKind
import ru.ngknn.nibby.domain.model.stock.DispositionResult
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PeriodState
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.PurchaseState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.SplitShare
import ru.ngknn.nibby.domain.model.stock.StockMovement
import ru.ngknn.nibby.domain.model.stock.TransferLink

/** Проверяет диапазоны и связи подтвержденных серверных снимков */
class DomainModelsTest {
    /** Значения поддерживают границы Long и не пропускают отрицательные суммы, количество и нулевую версию */
    @Test
    fun keepsFullLongRange() {
        assertEquals(0L, MoneyMinor(0).value)
        assertEquals(Long.MAX_VALUE, MoneyMinor(Long.MAX_VALUE).value)
        assertEquals(0L, Quantity(0).value)
        assertEquals(Long.MAX_VALUE, Quantity(Long.MAX_VALUE).value)
        assertEquals(Long.MAX_VALUE, ResourceVersion(Long.MAX_VALUE).value)
        assertThrows(IllegalArgumentException::class.java) { MoneyMinor(-1) }
        assertThrows(IllegalArgumentException::class.java) { Quantity(Long.MIN_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { ResourceVersion(0) }
        assertThrows(IllegalArgumentException::class.java) { Barcode("1234567") }
        assertThrows(IllegalArgumentException::class.java) { InvitationCode(" AbCd-1234") }
        assertFalse(invite.toString().contains(invite.value))
    }

    /** Коллекции снимка отделены от исходного списка и защищены от внешней правки */
    @Test
    fun snapshotsCopyCollections() {
        val members = mutableListOf(other, actor)
        val selection = SplitSelection.Equal.create(members)
        val lots = mutableListOf(purchase())
        val page = Page.create(lots, 20, now)
        val issues = mutableListOf(FieldIssue("name", "FORMAT"))
        val error = DomainError.Validation.create(issues, ValidationOrigin.SERVER, RemoteProblem("VALIDATION_ERROR", id(25)))
        val shares = shares.toMutableList()
        val owner = Ownership.User.create(other, SplitMode.EQUAL, shares)
        members.clear()
        lots.clear()
        issues.clear()
        shares.clear()
        assertEquals(listOf(other, actor), selection.participantUserIds)
        assertEquals(1, page.items.size)
        assertEquals(listOf(FieldIssue("name", "FORMAT")), error.issues)
        assertEquals(2, owner.shares.size)
        assertThrows(UnsupportedOperationException::class.java) { (page.items as MutableList).clear() }
        assertThrows(UnsupportedOperationException::class.java) { (selection.participantUserIds as MutableList).reverse() }
        assertFalse(page.isLastPage)
        assertTrue(Page.create(emptyList<PurchaseLot>(), null, now).isLastPage)
        assertThrows(IllegalArgumentException::class.java) { Page.create(emptyList<PurchaseLot>(), -1, now) }
    }

    /** Снимок хранит время получения отдельно от asOf и отличает устаревание от отсутствия кеша */
    @Test
    fun keepsReadMetadataAndFreshnessReasons() {
        val network = ReadSnapshot(memberGroup, later, now)
        assertEquals(now, network.confirmedAt)
        assertEquals(later, network.fetchedAt)
        assertFalse(network.isPersisted)

        val cached = ReadSnapshot(memberGroup, later, isPersisted = true)
        assertEquals(later, cached.confirmedAt)
        assertTrue(cached.isPersisted)
        for (reason in listOf(StaleReason.CHECKING, StaleReason.INVALIDATED, StaleReason.EXPIRED, StaleReason.OFFLINE)) {
            assertEquals(reason, ReadState.Data(cached, Freshness.STALE, reason).staleReason)
        }
        assertEquals(
            DomainError.LocalStorage,
            ReadState.Data(network, Freshness.CURRENT, refreshError = DomainError.LocalStorage).refreshError,
        )
        assertThrows(IllegalArgumentException::class.java) { ReadState.Data(cached, Freshness.STALE) }
        assertThrows(IllegalArgumentException::class.java) { ReadState.Data(cached, Freshness.STALE, StaleReason.REFRESH_FAILED) }
        assertThrows(
            IllegalArgumentException::class.java,
        ) { ReadState.Data(network, Freshness.CURRENT, refreshError = DomainError.Offline) }
        assertThrows(IllegalArgumentException::class.java) { DomainError.RateLimited(-1) }
        assertEquals(5L, DomainError.RateLimited(5).retryAfterSeconds)
    }

    /** Код доступен для администратора, историческое членство требует даты завершения */
    @Test
    fun checksGroupAndMembershipSnapshots() {
        assertEquals(invite, GroupDetails.create(adminGroup, invite).invitationCode)
        assertNull(GroupDetails.create(adminGroup).invitationCode)
        assertThrows(IllegalArgumentException::class.java) { GroupDetails.create(memberGroup, invite) }
        assertThrows(IllegalArgumentException::class.java) {
            Membership.create(member.id, groupId, actor, "Саша", GroupRole.MEMBER, MembershipState.LEFT, now, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            Membership.create(member.id, groupId, actor, "Саша", GroupRole.MEMBER, MembershipState.EXCLUDED, later, now)
        }
        assertThrows(IllegalArgumentException::class.java) { InventoryBlocker(lotId, periodId, OwnerKind.USER, null, one) }
        assertThrows(IllegalArgumentException::class.java) { ExitConditions.create(true, emptyList(), emptyList(), false, -1) }
    }

    /** Учетный период проверяет диапазоны, доли и условия бесплатного остатка */
    @Test
    fun checksPeriodInvariantsWithoutOverflow() {
        val maxShares = listOf(SplitShare(actor, MoneyMinor(Long.MAX_VALUE), 0), SplitShare(other, zero, 1))
        val maxOwner = Ownership.User.create(other, SplitMode.EQUAL, maxShares)
        assertEquals(maxShares, period(ownership = maxOwner, baseCost = Long.MAX_VALUE).ownership.let { (it as Ownership.User).shares })

        val overflowing = Ownership.User.create(other, SplitMode.EQUAL, listOf(maxShares[0], SplitShare(other, MoneyMinor(1), 1)))
        assertThrows(IllegalArgumentException::class.java) { period(ownership = overflowing, baseCost = Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { period(ownership = equal, baseCost = 101) }
        assertThrows(IllegalArgumentException::class.java) { Ownership.User.create(other, SplitMode.EQUAL) }
        assertThrows(IllegalArgumentException::class.java) { Ownership.User.create(other, SplitMode.PERSONAL, shares) }
        assertThrows(IllegalArgumentException::class.java) { Ownership.User.create(other, SplitMode.EQUAL, listOf(shares[0], shares[0])) }
        assertThrows(IllegalArgumentException::class.java) { SplitShare(actor, zero, -1) }
        assertThrows(IllegalArgumentException::class.java) { period(ownership = Ownership.Group) }
        assertThrows(IllegalArgumentException::class.java) { period(baseQuantity = 0) }
        assertThrows(IllegalArgumentException::class.java) { period(remainingQuantity = 4) }
        assertThrows(IllegalArgumentException::class.java) { period(remainingCost = 101) }
        assertThrows(IllegalArgumentException::class.java) { period(state = PeriodState.CLOSED) }
        assertEquals(later, period(remainingQuantity = 0, remainingCost = 0, state = PeriodState.VOID).closedAt)
    }

    /** Активная партия требует собственного активного периода, удаленная партия остается в истории */
    @Test
    fun checksPurchaseAndMovementRelations() {
        assertThrows(IllegalArgumentException::class.java) { purchase(period = null) }
        assertThrows(IllegalArgumentException::class.java) { purchase(state = PurchaseState.DELETED) }
        assertThrows(IllegalArgumentException::class.java) { purchase(period = period(lot = LotId(id(96)))) }
        assertNull(purchase(period = null, state = PurchaseState.DELETED).currentPeriod)

        val movement = StockMovement.Consumption(consumptionId, periodId, actor, one, zero, now, cancellationId)
        assertThrows(IllegalArgumentException::class.java) { movement.copy(cancellationId = movement.id) }
        assertThrows(IllegalArgumentException::class.java) { movement.copy(quantity = Quantity(0)) }
        assertThrows(IllegalArgumentException::class.java) { TransferLink(transferId, periodId, periodId) }
        assertThrows(
            IllegalArgumentException::class.java,
        ) { HistoryDetails.Stock(movement, period(id = nextPeriodId), null, lotId, "Йогурт") }
        assertThrows(IllegalArgumentException::class.java) {
            ConsumptionResult.create(movement, period(), listOf(charge().copy(consumptionId = null)), now)
        }
        val disposition =
            StockMovement.Disposition(
                transferId,
                periodId,
                actor,
                one,
                zero,
                now,
                DispositionKind.GIVE_TO_GROUP,
                null,
                nextPeriodId,
            )
        assertThrows(IllegalArgumentException::class.java) { disposition.copy(targetPeriodId = null) }
        assertThrows(IllegalArgumentException::class.java) { DispositionResult(disposition, period(), null, now) }
    }

    /** Направление положительного долга принадлежит паре, нулевой долг не имеет сторон */
    @Test
    fun checksDebtAndSettlementLinks() {
        assertNull(balance(0).debtorUserId)
        assertNull(balance(0).creditorUserId)
        assertEquals(other, balance(25, other, actor).debtorUserId)
        assertThrows(IllegalArgumentException::class.java) { balance(25, debtor = former) }
        assertThrows(IllegalArgumentException::class.java) { DebtPair.create(actor, other, actor, other, zero) }
        assertThrows(IllegalArgumentException::class.java) { DebtPair.create(actor, actor, null, null, zero) }
        assertThrows(IllegalArgumentException::class.java) { charge(debtor = actor, creditor = actor) }
        assertThrows(IllegalArgumentException::class.java) { charge(amount = 0) }
        assertThrows(IllegalArgumentException::class.java) { operation(state = DebtOperationState.STALE) }
        assertThrows(IllegalArgumentException::class.java) { operation(initiator = former) }
        assertThrows(IllegalArgumentException::class.java) { debtResult(parts = listOf(allocation)) }
        assertThrows(IllegalArgumentException::class.java) {
            debtResult(
                operation(state = DebtOperationState.CONFIRMED),
                parts = listOf(allocation.copy(debtOperationId = DebtOperationId(id(30)))),
            )
        }
        assertThrows(IllegalArgumentException::class.java) { allocation.copy(position = -1) }
        assertThrows(IllegalArgumentException::class.java) { allocation.copy(amount = zero) }
    }

    /** Связь перехода требуется только у завершенного выкупа */
    @Test
    fun checksBuyoutStateAndTransfer() {
        assertThrows(IllegalArgumentException::class.java) { buyout(BuyoutState.COMPLETED, transfer = null) }
        assertThrows(IllegalArgumentException::class.java) { buyout(transfer = transferId) }
        assertThrows(IllegalArgumentException::class.java) { buyout(split = SplitSelection.Equal.create(emptyList())) }
        assertThrows(IllegalArgumentException::class.java) { buyout(split = SplitSelection.Equal.create(listOf(actor, actor))) }
        assertThrows(IllegalArgumentException::class.java) { buyout(quantity = Quantity(0)) }
        assertThrows(IllegalArgumentException::class.java) { BuyoutResult(buyout(BuyoutState.COMPLETED), null, null, now) }
        assertThrows(IllegalArgumentException::class.java) { BuyoutResult(buyout(), null, period(), now) }
    }
}
