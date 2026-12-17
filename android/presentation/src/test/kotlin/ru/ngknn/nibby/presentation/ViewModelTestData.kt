package ru.ngknn.nibby.presentation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PeriodState
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.PurchaseState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule : TestWatcher() {
    val dispatcher = StandardTestDispatcher()

    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)

    override fun finished(description: Description) = Dispatchers.resetMain()
}

internal val account = User(UserId(UUID(0, 1)), "Анна", "anna@example.com")
internal val firstGroup = Group(GroupId(UUID(0, 2)), "Дом", "RUB", GroupRole.ADMIN, Instant.EPOCH)
internal val secondGroup = Group(GroupId(UUID(0, 3)), "Дача", "RUB", GroupRole.MEMBER, Instant.EPOCH)

internal fun <T> snapshot(
    items: List<T>,
    reason: StaleReason? = null,
    error: DomainError? = null,
): ReadState.Data<Page<T>> =
    ReadState.Data(
        ReadSnapshot(Page.create(items, null, Instant.EPOCH), Instant.EPOCH, isPersisted = true),
        if (reason == null) Freshness.CURRENT else Freshness.STALE,
        reason,
        error,
    )

internal fun lot(
    id: Long,
    ownership: Ownership = Ownership.User.create(account.id, SplitMode.PERSONAL),
    remaining: Long = 900,
): PurchaseLot {
    val lotId = LotId(UUID(0, id))
    val cost = MoneyMinor(0)
    return PurchaseLot.create(
        lotId,
        firstGroup.id,
        "Молоко",
        ProductUnit.ML,
        null,
        Quantity(1000),
        cost,
        LocalDate.of(2026, 12, 1),
        account.id,
        account.id,
        PurchaseState.ACTIVE,
        ResourceVersion(1),
        AccountingPeriod.create(
            PeriodId(UUID(1, id)),
            lotId,
            ownership,
            Quantity(1000),
            cost,
            Quantity(remaining),
            cost,
            PeriodState.ACTIVE,
            Instant.EPOCH,
            null,
        ),
        Instant.EPOCH,
    )
}
