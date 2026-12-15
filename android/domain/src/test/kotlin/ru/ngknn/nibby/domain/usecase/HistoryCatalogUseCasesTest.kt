package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeBarcodeScanner
import ru.ngknn.nibby.domain.fixture.FakeHistoryRepository
import ru.ngknn.nibby.domain.fixture.FakeProductCatalogRepository
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.cancellationId
import ru.ngknn.nibby.domain.fixture.consumptionId
import ru.ngknn.nibby.domain.fixture.current
import ru.ngknn.nibby.domain.fixture.former
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.later
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.one
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.pageRequest
import ru.ngknn.nibby.domain.fixture.period
import ru.ngknn.nibby.domain.fixture.periodId
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.CatalogUnavailableReason
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.model.catalog.CatalogSource
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.model.history.HistoryKind
import ru.ngknn.nibby.domain.model.history.HistoryResourceRef
import ru.ngknn.nibby.domain.model.stock.StockMovement
import ru.ngknn.nibby.domain.usecase.catalog.LookupProductUseCase
import ru.ngknn.nibby.domain.usecase.catalog.ScanBarcodeUseCase
import ru.ngknn.nibby.domain.usecase.history.GetHistoryUseCase

/** Проверяет фильтр истории, сохраненные события и ручной путь после ошибки камеры */
class HistoryCatalogUseCasesTest {
    /** История сохраняет неактивного автора, списание и отдельную отмену */
    @Test
    fun observesFilteredHistoryInServerOrder() =
        runTest {
            val repository = FakeHistoryRepository()
            val getHistory = GetHistoryUseCase(repository)
            val filter = HistoryFilter(lotId = lotId, actorUserId = former, from = now, to = later.plusSeconds(1))
            val source = StockMovement.Consumption(consumptionId, periodId, former, one, MoneyMinor(33), now, cancellationId)
            val cancellation =
                StockMovement.Cancellation(
                    cancellationId,
                    periodId,
                    former,
                    one,
                    MoneyMinor(33),
                    later,
                    consumptionId,
                    "Ошибка",
                )
            val recorded = event(HistoryKind.RECORD_CONSUMPTION, source, 18)
            val cancelled = event(HistoryKind.CANCEL_CONSUMPTION, cancellation, 19)
            val events = page(listOf(cancelled, recorded), 6)
            repository.historyFlow = reading(events)
            assertEquals(current(events), getHistory(groupId, filter, pageRequest).first())
            val consumptionFilter = filter.copy(kind = HistoryKind.RECORD_CONSUMPTION)
            val consumptionHistory = page(listOf(recorded))
            repository.historyFlow = reading(consumptionHistory)
            assertEquals(current(consumptionHistory), getHistory(groupId, consumptionFilter).first())
            val invalidFilter = filter.copy(from = later, to = now, kind = HistoryKind("а".repeat(41)))
            val invalid = getHistory(groupId, invalidFilter, PageRequest(offset = -1)).first() as ReadState.Unavailable
            assertValidation(invalid.error, "from", "kind", "offset")
            assertEquals(
                listOf(
                    call("observeHistory", groupId, filter, pageRequest),
                    call("observeHistory", groupId, consumptionFilter, PageRequest()),
                ),
                repository.calls.all,
            )
        }

    /** Сканер игнорирует неподходящие кадры, сохраняет нули и останавливается после первого кода */
    @Test
    fun scansOnlyFirstValidBarcode() =
        runTest {
            val scanner = FakeBarcodeScanner()
            var continued = false
            var released = false
            scanner.stream =
                flow {
                    try {
                        emit(Outcome.Success("123"))
                        emit(Outcome.Success("00123456"))
                        continued = true
                        emit(Outcome.Success("00123456"))
                    } finally {
                        released = true
                    }
                }
            val result = ScanBarcodeUseCase(scanner)().toList()
            assertEquals(listOf(Outcome.Success(Barcode("00123456"))), result)
            assertFalse(continued)
            assertTrue(released)
        }

    /** Ошибка камеры возвращается сразу, отмена коллектора освобождает источник */
    @Test
    fun preservesCameraFailureAndCancelsCollection() =
        runTest {
            val scanner = FakeBarcodeScanner()
            val scan = ScanBarcodeUseCase(scanner)
            val denied = Outcome.Failure(DomainError.CameraPermissionDenied)
            scanner.stream = flowOf(denied, Outcome.Success("00123456"))
            assertEquals(listOf(denied), scan().toList())

            var released = false
            scanner.stream =
                flow {
                    try {
                        emit(Outcome.Success("unsupported"))
                        awaitCancellation()
                    } finally {
                        released = true
                    }
                }
            val job = launch(start = CoroutineStart.UNDISPATCHED) { scan().collect { fail("Unexpected scan result") } }
            job.cancel()
            job.join()
            assertTrue(released)
        }

    /** Каталог получает проверенный код и сохраняет разницу между отсутствием и сбоем */
    @Test
    fun looksUpBarcodeWithManualFallbackErrors() =
        runTest {
            val repository = FakeProductCatalogRepository()
            val lookup = LookupProductUseCase(repository)
            val barcode = Barcode("00123456")
            val product = CatalogProduct(barcode, "Йогурт", CatalogSource.OPEN_FOOD_FACTS, now)
            val results =
                listOf(
                    Outcome.Success(product),
                    Outcome.Failure(DomainError.CatalogNotFound()),
                    Outcome.Failure(DomainError.CatalogUnavailable(CatalogUnavailableReason.TIMEOUT)),
                )
            for (result in results) {
                repository.lookupResult = result
                assertSame(result, lookup(" 00123456 "))
            }
            assertValidation(lookup("００１２３４５６"), "barcode")
            assertEquals(List(results.size) { call("lookup", barcode) }, repository.calls.all)
        }

    private fun event(
        kind: HistoryKind,
        movement: StockMovement,
        sequence: Long,
    ): HistoryEvent =
        HistoryEvent.create(
            HistoryEventId(id(sequence)),
            former,
            kind,
            sequence,
            HistoryResourceRef("STOCK_OPERATION", movement.id.value),
            movement.quantity,
            movement.cost,
            null,
            null,
            emptyList(),
            null,
            movement.createdAt,
            HistoryDetails.Stock(movement, period(), null, lotId, "Йогурт"),
        )
}
