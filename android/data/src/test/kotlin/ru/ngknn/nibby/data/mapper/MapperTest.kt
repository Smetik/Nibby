package ru.ngknn.nibby.data.mapper

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.data.remote.dto.CancellationDto
import ru.ngknn.nibby.data.remote.dto.CancellationResultDto
import ru.ngknn.nibby.data.remote.dto.CatalogProductDto
import ru.ngknn.nibby.data.remote.dto.ConsumedResultDto
import ru.ngknn.nibby.data.remote.dto.ConsumptionDto
import ru.ngknn.nibby.data.remote.dto.DispositionDto
import ru.ngknn.nibby.data.remote.dto.DispositionResultDto
import ru.ngknn.nibby.data.remote.dto.HistoryEventDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.dto.PeriodDto
import ru.ngknn.nibby.data.remote.dto.PurchaseLotDto
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import java.time.Instant
import java.util.UUID

/** Проверяет снимки и точные формы запросов мапперов */
internal class MapperTest {
    @Test
    fun mapsLongQuantitiesAndGroupOwnership() {
        val period =
            wireJson
                .decodeFromString<PeriodDto>(
                    """
                    {"id":"$PERIOD","lotId":"$LOT","ownerKind":"GROUP","ownerUserId":null,"mode":null,"baseQuantity":5000000000,
                    "baseCostMinor":0,"remainingQuantity":4000000000,"remainingCostMinor":0,"state":"ACTIVE",
                    "openedAt":"$TIME","closedAt":null,"shares":[]}
                    """.trimIndent(),
                ).toDomain()
        assertEquals(Ownership.Group, period.ownership)
        assertEquals(Quantity(4_000_000_000), period.remainingQuantity)
    }

    @Test
    fun mapsDeletedLotAndKeepsBarcodeZeros() {
        val dto =
            wireJson.decodeFromString<PurchaseLotDto>(
                """
                {"id":"$LOT","groupId":"$GROUP","name":"Milk","unit":"ML","barcode":"0012345678905",
                "initialQuantity":5000000000,"initialCostMinor":4000000000,"purchaseDate":"2026-12-15",
                "payerUserId":"$USER","authorUserId":"$OTHER","state":"DELETED","version":2,
                "currentPeriod":null,"createdAt":"$TIME"}
                """.trimIndent(),
            )
        val lot = dto.toDomain()
        assertNull(lot.currentPeriod)
        assertEquals(Barcode("0012345678905"), lot.barcode)
        assertEquals(MoneyMinor(4_000_000_000), lot.initialCost)
        assertEquals(UUID.fromString(USER), lot.payerUserId.value)
        assertEquals(UUID.fromString(OTHER), lot.authorUserId.value)
        assertEquals("0012345678905", CatalogProductDto("0012345678905", "Milk", "OPEN_FOOD_FACTS", TIME).toDomain().barcode.value)
    }

    @Test
    fun rejectsInvalidPeriodsAndMissingRequiredNull() {
        val malformed =
            """
            {"id":"$PERIOD","lotId":"$LOT","ownerKind":"USER","ownerUserId":"$USER","mode":"UNKNOWN","baseQuantity":2,
            "baseCostMinor":0,"remainingQuantity":1,"remainingCostMinor":0,"state":"ACTIVE","openedAt":"$TIME","closedAt":null,"shares":[]}
            """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) { wireJson.decodeFromString<PeriodDto>(malformed).toDomain() }
        assertThrows(SerializationException::class.java) {
            wireJson.decodeFromString<PeriodDto>(malformed.replace("\"closedAt\":null,", ""))
        }
    }

    @Test
    fun keepsClearsAndReplacesBarcodeInPatch() {
        val version = ResourceVersion(4)
        val keep = PurchaseChange.Metadata(name = "Milk").toDto(version)
        val clear = PurchaseChange.Metadata(barcode = BarcodeChange.Set(null)).toDto(version)
        val replace = PurchaseChange.Metadata(barcode = BarcodeChange.Set(Barcode("00123456"))).toDto(version)
        assertEquals(JsonPrimitive("METADATA"), keep["changeKind"])
        assertFalse("barcode" in keep)
        assertTrue("barcode" in clear)
        assertEquals(JsonNull, clear["barcode"])
        assertEquals(JsonPrimitive("00123456"), replace["barcode"])
        val financial = PurchaseChange.Financial(Quantity(4_000_000_000), MoneyMinor(3), SplitSelection.Personal).toDto(version)
        assertEquals(JsonPrimitive("FINANCIAL"), financial["changeKind"])
        assertEquals(JsonPrimitive(4_000_000_000L), financial["quantity"])
        assertEquals(JsonPrimitive(4L), financial["expectedVersion"])
        assertFalse("participantUserIds" in financial)
    }

    @Test
    fun preservesShareOrderAndRejectsBadAmounts() {
        val body =
            """
            {"id":"$PERIOD","lotId":"$LOT","ownerKind":"USER","ownerUserId":"$USER","mode":"EQUAL","baseQuantity":3,
            "baseCostMinor":100,"remainingQuantity":3,"remainingCostMinor":100,"state":"ACTIVE","openedAt":"$TIME","closedAt":null,
            "shares":[{"userId":"$OTHER","amountMinor":51,"roundingOrder":2},{"userId":"$USER","amountMinor":49,"roundingOrder":0}]}
            """.trimIndent()
        val period = wireJson.decodeFromString<PeriodDto>(body).toDomain()
        val ownership = period.ownership as Ownership.User
        assertEquals(listOf(2, 0), ownership.shares.map { it.roundingOrder })
        assertEquals(listOf(51L, 49L), ownership.shares.map { it.amount.value })
        assertThrows(IllegalArgumentException::class.java) {
            wireJson.decodeFromString<PeriodDto>(body.replace("amountMinor\":49", "amountMinor\":48")).toDomain()
        }
    }

    @Test
    fun checksPageSizeAndProgressWithoutSorting() {
        val page = PageDto(listOf(8, 2), 5, TIME).toDomain(PageRequest(2, 3)) { it }
        assertEquals(listOf(8, 2), page.items)
        assertEquals(5, page.nextOffset)
        assertEquals(Instant.parse(TIME), page.asOf)
        assertTrue(PageDto(emptyList<Int>(), null, TIME).toDomain(PageRequest(2, 5)) { it }.isLastPage)
        assertThrows(IllegalArgumentException::class.java) {
            PageDto(listOf(1), 3, TIME).toDomain(PageRequest(2, 3)) { it }
        }
        assertThrows(IllegalArgumentException::class.java) {
            PageDto(listOf(1, 2, 3), null, TIME).toDomain(PageRequest(2, 3)) { it }
        }
    }

    @Test
    fun keepsNewHistoryKindButRejectsUnknownDetailsType() {
        val body =
            """
            {"id":"$LOT","actorUserId":"$USER","kind":"A_FUTURE_GROUP_ACTION","sequence":5,"resourceType":"GROUP","resourceId":"$GROUP",
            "quantity":null,"amountMinor":null,"beforeVersion":null,"afterVersion":null,"relatedIds":[],"reason":null,
            "createdAt":"$TIME","details":{"type":"GROUP","name":"Example"}}
            """.trimIndent()
        val group = GroupId(UUID.fromString(GROUP))
        val event = wireJson.decodeFromString<HistoryEventDto>(body).toDomain(group)
        assertEquals("A_FUTURE_GROUP_ACTION", event.kind.value)
        assertEquals(HistoryDetails.GroupAction(name = "Example"), event.details)
        assertThrows(IllegalArgumentException::class.java) {
            wireJson.decodeFromString<HistoryEventDto>(body.replace("\"type\":\"GROUP\"", "\"type\":\"FUTURE\"")).toDomain(group)
        }
    }

    @Test
    fun mapsStockReceiptsAndRejectsAnUnrelatedPeriod() {
        val period =
            wireJson.decodeFromString<PeriodDto>(
                """
                {"id":"$PERIOD","lotId":"$LOT","ownerKind":"GROUP","ownerUserId":null,"mode":null,"baseQuantity":3,
                "baseCostMinor":0,"remainingQuantity":2,"remainingCostMinor":0,"state":"ACTIVE",
                "openedAt":"$TIME","closedAt":null,"shares":[]}
                """.trimIndent(),
            )
        val consumption = ConsumptionDto(LOT, PERIOD, USER, 1, 0, TIME, null)
        val consumed = ConsumedResultDto(consumption, period, emptyList(), TIME).toDomain()
        assertEquals(Quantity(1), consumed.consumption.quantity)
        assertEquals(consumed.period.id, consumed.consumption.periodId)

        val cancellation = CancellationDto(OTHER, LOT, USER, "Duplicate entry", 1, 0, TIME)
        val canceled = CancellationResultDto(cancellation, period, listOf(USER), listOf(OTHER), TIME).toDomain()
        assertEquals(consumed.consumption.id, canceled.cancellation.consumptionId)
        assertEquals(UUID.fromString(USER), canceled.voidedChargeIds.single().value)
        assertEquals(UUID.fromString(OTHER), canceled.reversedOffsetIds.single().value)

        val discard = DispositionDto(LOT, PERIOD, USER, "DISCARD", 1, 0, null, TIME)
        assertNull(DispositionResultDto(discard, period, null, TIME).toDomain().transfer)
        assertThrows(IllegalArgumentException::class.java) {
            val wrongPeriod = ConsumptionDto(LOT, GROUP, USER, 1, 0, TIME, null)
            ConsumedResultDto(wrongPeriod, period, emptyList(), TIME).toDomain()
        }
    }

    private companion object {
        const val GROUP = "00000000-0000-0000-0000-000000000001"
        const val LOT = "00000000-0000-0000-0000-000000000002"
        const val PERIOD = "00000000-0000-0000-0000-000000000003"
        const val USER = "00000000-0000-0000-0000-000000000004"
        const val OTHER = "00000000-0000-0000-0000-000000000005"
        const val TIME = "2026-12-15T12:00:00Z"
    }
}
