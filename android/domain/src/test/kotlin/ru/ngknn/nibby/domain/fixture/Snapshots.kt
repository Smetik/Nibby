package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.AllocationId
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.CommandId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.Charge
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationKind
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.SettlementAllocation
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PeriodState
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.PurchaseState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.SplitShare
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

internal fun id(n: Long) = UUID(0, n)

internal val actor = UserId(id(1))
internal val other = UserId(id(2))
internal val former = UserId(id(3))
internal val groupId = GroupId(id(4))
internal val anotherGroupId = GroupId(id(5))
internal val lotId = LotId(id(6))
internal val periodId = PeriodId(id(7))
internal val nextPeriodId = PeriodId(id(8))
internal val consumptionId = StockOperationId(id(9))
internal val cancellationId = StockOperationId(id(10))
internal val transferId = StockOperationId(id(11))
internal val chargeId = ChargeId(id(12))
internal val operationId = DebtOperationId(id(13))
internal val buyoutId = BuyoutId(id(14))
internal val version = ResourceVersion(7)
internal val now = Instant.parse("2026-10-12T10:00:00Z")
internal val later = now.plusSeconds(5)
internal val date = LocalDate.parse("2026-10-11")
internal val buyerContext = CommandContext(CommandId(id(15)), actor)
internal val creditorContext = CommandContext(CommandId(id(16)), other)
internal val profile = User(actor, "Саша", "user@example.test")
internal val invite = InvitationCode("AbCd-1234")
internal val zero = MoneyMinor(0)
internal val one = Quantity(1)
internal val pageRequest = PageRequest(2, 4)
internal val adminGroup = Group(groupId, "Квартира", "RUB", GroupRole.ADMIN, now)
internal val memberGroup = adminGroup.copy(myRole = GroupRole.MEMBER)
internal val member = Membership.create(MembershipId(id(17)), groupId, actor, "Саша", GroupRole.MEMBER, MembershipState.ACTIVE, now, null)
internal val byConsumption = Ownership.User.create(other, SplitMode.BY_CONSUMPTION)
internal val personal = Ownership.User.create(other, SplitMode.PERSONAL)
internal val shares = listOf(SplitShare(other, MoneyMinor(67), 0), SplitShare(actor, MoneyMinor(33), 1))
internal val equal = Ownership.User.create(other, SplitMode.EQUAL, shares)
internal val equalSelection = SplitSelection.Equal.create(listOf(other, actor))

internal fun period(
    id: PeriodId = periodId,
    lot: LotId = lotId,
    ownership: Ownership = byConsumption,
    baseQuantity: Long = 3,
    baseCost: Long = 100,
    remainingQuantity: Long = baseQuantity,
    remainingCost: Long = baseCost,
    state: PeriodState = PeriodState.ACTIVE,
): AccountingPeriod =
    AccountingPeriod.create(
        id,
        lot,
        ownership,
        Quantity(baseQuantity),
        MoneyMinor(baseCost),
        Quantity(remainingQuantity),
        MoneyMinor(remainingCost),
        state,
        now,
        if (state == PeriodState.ACTIVE) null else later,
    )

internal fun purchase(
    id: LotId = lotId,
    period: AccountingPeriod? = period(lot = id),
    state: PurchaseState = PurchaseState.ACTIVE,
    cost: MoneyMinor = MoneyMinor(100),
): PurchaseLot =
    PurchaseLot.create(
        id,
        groupId,
        "Йогурт",
        ProductUnit.PCS,
        Barcode("00123456"),
        Quantity(3),
        cost,
        date,
        other,
        actor,
        state,
        version,
        period,
        now,
    )

internal fun charge(
    id: ChargeId = chargeId,
    amount: Long = 33,
    debtor: UserId = actor,
    creditor: UserId = other,
    settled: Long = 0,
    outstanding: Long = amount,
): Charge =
    Charge(
        id,
        periodId,
        consumptionId,
        debtor,
        creditor,
        MoneyMinor(amount),
        MoneyMinor(settled),
        zero,
        MoneyMinor(outstanding),
        6,
        false,
        now,
    )

internal fun balance(
    amount: Long = 100,
    debtor: UserId = actor,
    creditor: UserId = other,
): DebtPair = DebtPair.create(actor, other, debtor.takeIf { amount > 0 }, creditor.takeIf { amount > 0 }, MoneyMinor(amount))

internal fun operation(
    kind: DebtOperationKind = DebtOperationKind.REPAYMENT,
    state: DebtOperationState = DebtOperationState.PENDING,
    initiator: UserId = actor,
): DebtOperation =
    DebtOperation.create(
        operationId,
        groupId,
        kind,
        actor,
        other,
        initiator,
        MoneyMinor(25),
        state,
        version,
        now,
        if (state == DebtOperationState.PENDING) null else later,
    )

internal val allocation = SettlementAllocation(AllocationId(id(18)), chargeId, operationId, MoneyMinor(25), 0)

internal fun debtResult(
    operation: DebtOperation = operation(),
    balance: DebtPair = balance(),
    parts: List<SettlementAllocation> = if (operation.state == DebtOperationState.CONFIRMED) listOf(allocation) else emptyList(),
): DebtOperationResult = DebtOperationResult.create(operation, parts, balance, now)

internal fun buyout(
    state: BuyoutState = BuyoutState.PROPOSED,
    split: SplitSelection = equalSelection,
    quantity: Quantity = Quantity(3),
    price: MoneyMinor = MoneyMinor(90),
    transfer: StockOperationId? = if (state == BuyoutState.COMPLETED) transferId else null,
    requestId: BuyoutId = buyoutId,
): Buyout =
    Buyout.create(
        requestId,
        groupId,
        periodId,
        other,
        actor,
        quantity,
        price,
        split,
        state,
        version,
        transfer,
        now,
        later,
    )

internal fun <T> page(
    items: List<T>,
    nextOffset: Int? = null,
): Page<T> = Page.create(items, nextOffset, now)

internal fun <T> current(value: T): ReadState.Data<T> = ReadState.Data(ReadSnapshot(value, later, now), Freshness.CURRENT)

internal fun <T> reading(value: T) = flowOf(current(value))
