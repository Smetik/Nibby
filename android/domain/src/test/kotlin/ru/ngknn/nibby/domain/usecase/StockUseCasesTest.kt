package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeConsumptionRepository
import ru.ngknn.nibby.domain.fixture.FakeInventoryRepository
import ru.ngknn.nibby.domain.fixture.FakePurchaseRepository
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.anotherGroupId
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.buyerContext
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.cancellationId
import ru.ngknn.nibby.domain.fixture.charge
import ru.ngknn.nibby.domain.fixture.chargeId
import ru.ngknn.nibby.domain.fixture.consumptionId
import ru.ngknn.nibby.domain.fixture.creditorContext
import ru.ngknn.nibby.domain.fixture.current
import ru.ngknn.nibby.domain.fixture.date
import ru.ngknn.nibby.domain.fixture.equal
import ru.ngknn.nibby.domain.fixture.equalSelection
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.later
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.nextPeriodId
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.one
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.pageRequest
import ru.ngknn.nibby.domain.fixture.period
import ru.ngknn.nibby.domain.fixture.periodId
import ru.ngknn.nibby.domain.fixture.personal
import ru.ngknn.nibby.domain.fixture.purchase
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.fixture.transferId
import ru.ngknn.nibby.domain.fixture.version
import ru.ngknn.nibby.domain.fixture.zero
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.CommandId
import ru.ngknn.nibby.domain.model.ConflictFacts
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.RuleViolationReason
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.CancellationResult
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.DispositionKind
import ru.ngknn.nibby.domain.model.stock.DispositionResult
import ru.ngknn.nibby.domain.model.stock.InventoryFilter
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.PurchaseState
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.StockMovement
import ru.ngknn.nibby.domain.model.stock.StockScope
import ru.ngknn.nibby.domain.model.stock.TransferLink
import ru.ngknn.nibby.domain.usecase.stock.AddPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.CancelConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.DeletePurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.DisposeRemainingUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.RecordConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.UpdatePurchaseUseCase

/** Проверяет снимки партий, точность команд и сохранение серверных стоимости и начислений */
class StockUseCasesTest {
    private val inventory = FakeInventoryRepository()
    private val purchases = FakePurchaseRepository()
    private val consumption = FakeConsumptionRepository()
    private val draft =
        NewPurchase(
            " Йогурт ",
            ProductUnit.PCS,
            Barcode("00123456"),
            Quantity(3),
            MoneyMinor(100),
            date,
            other,
            SplitSelection.ByConsumption,
        )

    /** Раздельные партии сохраняются вместе с фильтром и смещением сервера */
    @Test
    fun observesSeparateLotsAndPreservesPagination() =
        runTest {
            val getInventory = GetInventoryUseCase(inventory)
            val filter = InventoryFilter(StockScope.ALL, " йогурт ", OwnerKind.USER, other, SplitMode.BY_CONSUMPTION)
            val rows = page(listOf(purchase(), purchase(id = LotId(id(22)))), nextOffset = 6)
            inventory.lotsFlow = reading(rows)

            assertEquals(current(rows), getInventory(groupId, filter, pageRequest).first())
            val invalid = getInventory(groupId, filter.copy(search = "а".repeat(161)), PageRequest(0)).first() as ReadState.Unavailable
            assertValidation(invalid.error, "limit", "search")
            inventory.lotsFlow = reading(page(emptyList()))
            assertEquals(current(page(emptyList<PurchaseLot>())), getInventory(groupId).first())
            assertEquals(current(page(emptyList<PurchaseLot>())), getInventory.available(groupId).first())
            assertEquals(
                listOf(
                    call("observeLots", groupId, filter.copy(search = "йогурт"), pageRequest),
                    call("observeLots", groupId, InventoryFilter(), PageRequest()),
                ),
                inventory.calls.all,
            )
        }

    /** Переключение группы отменяет старую подписку и дает снимок новой */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun cancelsPreviousInventoryFlowWhenGroupChanges() =
        runTest {
            var oldCancelled = false
            val group = MutableStateFlow(groupId)
            val oldPage = current(page(listOf(purchase())))
            val newPage = current(page(emptyList<PurchaseLot>()))
            inventory.lotsFlow =
                flow {
                    try {
                        emit(oldPage)
                        awaitCancellation()
                    } finally {
                        oldCancelled = true
                    }
                }
            val events = mutableListOf<ReadState<Page<PurchaseLot>>>()
            val getInventory = GetInventoryUseCase(inventory)
            val job = backgroundScope.launch { group.flatMapLatest { getInventory(it) }.collect { events += it } }
            testScheduler.runCurrent()

            inventory.lotsFlow = flowOf(ReadState.Loading, newPage)
            group.value = anotherGroupId
            testScheduler.runCurrent()
            assertTrue(oldCancelled)
            assertEquals(listOf(oldPage, ReadState.Loading, newPage), events)
            assertEquals(listOf(groupId, anotherGroupId), inventory.calls.all.map { it.arguments.first() })
            job.cancel()
        }

    /** Карточка различает активную исчерпанную и удаленную партии */
    @Test
    fun observesLotWithZeroStockAndDeletedLot() =
        runTest {
            val exhausted = purchase(period = period(remainingQuantity = 0, remainingCost = 0))
            val deleted = purchase(period = null, state = PurchaseState.DELETED)
            val stale =
                ReadState.Data(
                    ReadSnapshot(exhausted, now, isPersisted = true),
                    Freshness.STALE,
                    StaleReason.REFRESH_FAILED,
                    DomainError.Timeout,
                )
            inventory.lotFlow = flowOf(stale, current(deleted))
            assertEquals(listOf(stale, current(deleted)), GetPurchaseUseCase(inventory)(groupId, lotId).toList())
            assertEquals(call("observeLot", groupId, lotId), inventory.calls.all.single())
        }

    /** Повторная подписка передает проверку доступа без подстановки прежнего снимка */
    @Test
    fun resubscribesToExactReadWithoutKeepingDataAfterAccessLoss() =
        runTest {
            val cached =
                ReadState.Data(
                    ReadSnapshot(purchase(), now, isPersisted = true),
                    Freshness.STALE,
                    StaleReason.REFRESH_FAILED,
                    DomainError.Offline,
                )
            val gone = ReadState.Unavailable(DomainError.NotFound())
            var requests = 0
            inventory.lotFlow =
                flow {
                    emit(ReadState.Loading)
                    requests++
                    emit(if (requests == 1) cached else gone)
                }
            val read = GetPurchaseUseCase(inventory)(groupId, lotId)
            assertEquals(listOf(ReadState.Loading, cached), read.toList())
            assertEquals(listOf(ReadState.Loading, gone), read.toList())
            assertEquals(call("observeLot", groupId, lotId), inventory.calls.all.single())
        }

    /** Покупка передает точные условия трех режимов и сохраняет серверные доли */
    @Test
    fun addsAllModesWithExplicitPayerUnitAndDate() =
        runTest {
            val add = AddPurchaseUseCase(purchases)
            val examples =
                listOf(
                    draft.copy(split = SplitSelection.Personal, totalCost = zero) to
                        purchase(period = period(ownership = personal, baseCost = 0), cost = zero),
                    draft.copy(split = equalSelection) to purchase(period = period(ownership = equal)),
                    draft to purchase(),
                )
            for ((input, stored) in examples) {
                val result = Outcome.Success(stored)
                purchases.addResult = result
                assertSame(result, add(groupId, input, buyerContext))
            }
            assertEquals(
                examples.map { (input, _) ->
                    call("add", groupId, input.copy(name = "Йогурт"), buyerContext)
                },
                purchases.calls.all,
            )

            val invalid =
                draft.copy(
                    name = "",
                    quantity = Quantity(0),
                    purchaseDate = date.withYear(0),
                    split = SplitSelection.Equal.create(listOf(other, other)),
                )
            assertValidation(add(groupId, invalid, buyerContext), "name", "quantity", "purchaseDate", "participantUserIds")
            assertValidation(add(groupId, draft.copy(split = SplitSelection.Equal.create(emptyList())), buyerContext), "participantUserIds")
            assertEquals(3, purchases.calls.all.size)
        }

    /** Метаданные сохраняют различие трех вариантов штрихкода, финансовая правка передает весь набор */
    @Test
    fun updatesMetadataAndFinancialTermsWithExactVersion() =
        runTest {
            val update = UpdatePurchaseUseCase(purchases)
            val changes =
                listOf(
                    PurchaseChange.Metadata(purchaseDate = date),
                    PurchaseChange.Metadata(barcode = BarcodeChange.Set(null)),
                    PurchaseChange.Metadata(barcode = BarcodeChange.Set(Barcode("00123457"))),
                    PurchaseChange.Financial(Quantity(4), MoneyMinor(Long.MAX_VALUE), equalSelection),
                )
            purchases.updateResult = Outcome.Success(purchase())
            for (change in changes) {
                assertSame(purchases.updateResult, update(groupId, lotId, version, change, buyerContext))
            }
            assertEquals(changes.map { call("update", groupId, lotId, version, it, buyerContext) }, purchases.calls.all)
            assertValidation(update(groupId, lotId, version, PurchaseChange.Metadata(), buyerContext), "change")
            assertValidation(
                update(groupId, lotId, version, PurchaseChange.Metadata(name = " ", purchaseDate = date.withYear(10000)), buyerContext),
                "name",
                "purchaseDate",
            )
            assertValidation(
                update(
                    groupId,
                    lotId,
                    version,
                    PurchaseChange.Financial(Quantity(0), zero, SplitSelection.Equal.create(emptyList())),
                    buyerContext,
                ),
                "quantity",
                "participantUserIds",
            )
            assertEquals(4, purchases.calls.all.size)
            val conflict = Outcome.Failure(DomainError.VersionConflict(ConflictFacts(lotId.value, currentVersion = ResourceVersion(8))))
            val forbidden = Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.EDIT_FORBIDDEN))
            for (failure in listOf(conflict, forbidden)) {
                purchases.updateResult = failure
                assertSame(failure, update(groupId, lotId, version, changes.first(), buyerContext))
            }
        }

    /** Удаление передает версию и сохраняет причины отказа */
    @Test
    fun deletesByExactVersionAndPreservesRuleViolations() =
        runTest {
            val delete = DeletePurchaseUseCase(purchases)
            val results =
                listOf(
                    Outcome.Success(Unit),
                    Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.DELETE_FORBIDDEN)),
                    Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.FORMER_MEMBER_RESTORATION)),
                )
            for (result in results) {
                purchases.deleteResult = result
                assertSame(result, delete(groupId, lotId, version, buyerContext))
            }
            assertEquals(List(3) { call("delete", groupId, lotId, version, buyerContext) }, purchases.calls.all)
        }

    /** Списание возвращает цену, начисления и конфликт без подстановки актуального остатка */
    @Test
    fun recordsConsumptionWithoutChangingAmountsOrRetryContext() =
        runTest {
            val record = RecordConsumptionUseCase(consumption)
            val input = ConsumptionInput(lotId, periodId, one)
            val movement = StockMovement.Consumption(consumptionId, periodId, actor, one, MoneyMinor(33), now, null)
            val receipt = ConsumptionResult.create(movement, period(remainingQuantity = 2, remainingCost = 67), listOf(charge()), now)
            val unknown = Outcome.Indeterminate(DomainError.TransportFailure)
            val unavailable = Outcome.Failure(DomainError.Offline)
            val conflict = Outcome.Failure(DomainError.InsufficientStock(ConflictFacts(periodId.value, currentQuantity = Quantity(0))))
            val changed = Outcome.Failure(DomainError.PeriodChanged(ConflictFacts(nextPeriodId.value, currentQuantity = Quantity(2))))
            val results = listOf(unknown, Outcome.Success(receipt), conflict, changed, unavailable)
            for (result in results) {
                consumption.recordResult = result
                assertSame(result, record(groupId, input, buyerContext))
            }
            assertValidation(record(groupId, input.copy(quantity = Quantity(0)), buyerContext), "quantity")
            assertEquals(List(results.size) { call("record", groupId, input, buyerContext) }, consumption.calls.all)
        }

    /** Сохраненная стоимость второго списания восстанавливается с серверными связями */
    @Test
    fun cancelsSpecificConsumptionAndPreservesServerReceipt() =
        runTest {
            val cancel = CancelConsumptionUseCase(consumption)
            val otherConsumptionId = StockOperationId(id(28))
            val input = CancelConsumptionInput(otherConsumptionId, " Ошибка ввода ")
            val movement =
                StockMovement.Cancellation(
                    cancellationId,
                    periodId,
                    actor,
                    one,
                    MoneyMinor(33),
                    now,
                    otherConsumptionId,
                    "Ошибка ввода",
                )
            val receipt =
                CancellationResult.create(
                    movement,
                    period(remainingQuantity = 2, remainingCost = 67),
                    listOf(chargeId),
                    listOf(OffsetId(id(27))),
                    later,
                )
            val success = Outcome.Success(receipt)
            val forbidden = Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.CANCELLATION_FORBIDDEN))
            for (result in listOf(success, success, forbidden)) {
                consumption.cancelResult = result
                assertSame(result, cancel(groupId, input, buyerContext))
            }
            assertValidation(cancel(groupId, input.copy(reason = "   "), buyerContext), "reason")
            assertEquals(List(3) { call("cancel", groupId, input.copy(reason = "Ошибка ввода"), buyerContext) }, consumption.calls.all)
        }

    /** Стоимости до и после отмены и нулевая стоимость берутся из ответов */
    @Test
    fun usesSavedCostsAcrossConsumptionAndCancellation() =
        runTest {
            val record = RecordConsumptionUseCase(consumption)
            val cancel = CancelConsumptionUseCase(consumption)
            val input = ConsumptionInput(lotId, periodId, one)

            suspend fun consume(
                index: Long,
                cost: Long,
                remaining: Long,
                remainingCost: Long,
            ): StockMovement.Consumption {
                val context = buyerContext.copy(commandId = CommandId(id(index + 30)))
                val movement =
                    StockMovement.Consumption(
                        StockOperationId(id(index + 40)),
                        periodId,
                        actor,
                        one,
                        MoneyMinor(cost),
                        now,
                        null,
                    )
                val snapshot = period(remainingQuantity = remaining, remainingCost = remainingCost)
                consumption.recordResult = Outcome.Success(ConsumptionResult.create(movement, snapshot, emptyList(), now))
                return (record(groupId, input, context) as Outcome.Success).value.consumption
            }
            assertEquals(MoneyMinor(33), consume(1, 33, 2, 67).cost)
            val second = consume(2, 33, 1, 34)
            assertEquals(MoneyMinor(33), second.cost)
            val cancellation = StockMovement.Cancellation(cancellationId, periodId, actor, one, MoneyMinor(33), later, second.id, "Ошибка")
            val restored =
                CancellationResult.create(
                    cancellation,
                    period(remainingQuantity = 2, remainingCost = 67),
                    emptyList(),
                    emptyList(),
                    later,
                )
            consumption.cancelResult = Outcome.Success(restored)
            assertEquals(Outcome.Success(restored), cancel(groupId, CancelConsumptionInput(second.id, "Ошибка"), buyerContext))
            assertEquals(MoneyMinor(33), consume(3, 33, 1, 34).cost)
            assertEquals(MoneyMinor(34), consume(4, 34, 0, 0).cost)

            val free = period(id = nextPeriodId, ownership = Ownership.Group, baseCost = 0, remainingQuantity = 2)
            val freeMovement = second.copy(periodId = free.id, cost = zero)
            val freeResult = ConsumptionResult.create(freeMovement, free, emptyList(), later)
            consumption.recordResult = Outcome.Success(freeResult)
            assertEquals(Outcome.Success(freeResult), record(groupId, input.copy(periodId = free.id), buyerContext))
        }

    /** Распоряжения передают различимые параметры и целевой бесплатный период */
    @Test
    fun disposesUsingActionAndExactPeriod() =
        runTest {
            val dispose = DisposeRemainingUseCase(inventory)
            val actions = listOf(DispositionAction.Discard(one, ""), DispositionAction.Take(), DispositionAction.GiveToGroup("Группе"))
            val kinds = listOf(DispositionKind.DISCARD, DispositionKind.TAKE, DispositionKind.GIVE_TO_GROUP)
            val inputs = actions.map { DispositionInput(lotId, periodId, it) }
            for ((input, kind) in inputs.zip(kinds)) {
                val give = kind == DispositionKind.GIVE_TO_GROUP
                val target = nextPeriodId.takeIf { give }
                val transfer = target?.let { TransferLink(transferId, periodId, it) }
                val movement =
                    StockMovement.Disposition(
                        transferId,
                        periodId,
                        other,
                        one,
                        MoneyMinor(33),
                        now,
                        kind,
                        input.action.reason,
                        target,
                    )
                val snapshot = if (give) period(id = nextPeriodId, ownership = Ownership.Group, baseCost = 0) else period()
                inventory.disposeResult = Outcome.Success(DispositionResult(movement, snapshot, transfer, now))
                assertSame(inventory.disposeResult, dispose(groupId, input, creditorContext))
            }
            assertValidation(
                dispose(groupId, inputs.first().copy(action = DispositionAction.Discard(Quantity(0), "а".repeat(501))), creditorContext),
                "quantity",
                "reason",
            )
            assertEquals(inputs.map { call("dispose", groupId, it, creditorContext) }, inventory.calls.all)
        }
}
