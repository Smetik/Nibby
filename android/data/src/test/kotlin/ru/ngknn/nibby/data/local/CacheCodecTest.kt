package ru.ngknn.nibby.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import ru.ngknn.nibby.data.local.mapper.SnapshotCodecs
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.remote.dto.DebtOperationResultDto
import ru.ngknn.nibby.data.remote.dto.GroupDetailsDto
import ru.ngknn.nibby.data.remote.dto.PurchaseLotDto
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.data.repository.ReadArea
import ru.ngknn.nibby.data.repository.ReadQuery
import ru.ngknn.nibby.domain.model.PageRequest
import java.time.Instant

/** Проверяет локальные форматы и непересекающиеся ключи снимков */
internal class CacheCodecTest {
    @Test
    fun stripsInvitationAndPreservesGroupSummary() {
        val raw = GroupDetailsDto(GROUP, "Example", "RUB", "ADMIN", TIME.toString(), "invite-secret")
        val key = ReadQuery(ReadArea.GROUP, "group").key(ACCOUNT)
        val snapshot = CachedSnapshot(key, SnapshotCodecs.group.pack(raw), TIME, null)
        assertFalse(requireNotNull(snapshot.content.header).contains("invite-secret"))
        val restored = SnapshotCodecs.group.unpack(snapshot).toDomain()
        assertNull(restored.invitationCode)
        assertEquals(raw.toDomain().group, restored.group)
        assertThrows(IllegalArgumentException::class.java) {
            SnapshotCodecs.group.unpack(snapshot.copy(payloadVersion = 2))
        }
    }

    @Test
    fun roundTripsADeletedLotWithExactLongValues() {
        val raw =
            wireJson.decodeFromString<PurchaseLotDto>(
                """
                {"id":"$GROUP","groupId":"$GROUP","name":"Milk","unit":"ML","barcode":"0012345678905",
                "initialQuantity":5000000000,"initialCostMinor":4000000000,"purchaseDate":"2026-12-15",
                "payerUserId":"$DEBTOR","authorUserId":"$CREDITOR","state":"DELETED","version":2,
                "currentPeriod":null,"createdAt":"$TIME"}
                """.trimIndent(),
            )
        val snapshot = CachedSnapshot(ReadQuery(ReadArea.STOCK, "lot").key(ACCOUNT), SnapshotCodecs.lot.pack(raw), TIME, null)
        assertEquals(raw.toDomain(), SnapshotCodecs.lot.unpack(snapshot).toDomain())
    }

    @Test
    fun roundTripsDebtAllocationsWithoutChangingOrderOrAmounts() {
        val raw =
            wireJson.decodeFromString<DebtOperationResultDto>(
                """
                {
                  "operation":{"id":"$GROUP","groupId":"$GROUP","kind":"REPAYMENT","debtorUserId":"$DEBTOR",
                    "creditorUserId":"$CREDITOR","initiatorUserId":"$DEBTOR","amountMinor":8000000002,"state":"CONFIRMED",
                    "version":2,"createdAt":"$TIME","resolvedAt":"$TIME"},
                  "allocations":[
                    {"id":"$DEBTOR","chargeId":"$GROUP","debtOperationId":"$GROUP","amountMinor":8000000000,"position":1},
                    {"id":"$CREDITOR","chargeId":"$DEBTOR","debtOperationId":"$GROUP","amountMinor":2,"position":2}
                  ],
                  "balance":{"firstUserId":"$DEBTOR","secondUserId":"$CREDITOR","debtorUserId":null,"creditorUserId":null,"amountMinor":0},
                  "asOf":"$TIME"
                }
                """.trimIndent(),
            )
        val key = ReadQuery(ReadArea.LEDGER, "debtOperation").key(ACCOUNT)
        val snapshot = CachedSnapshot(key, SnapshotCodecs.debtRequest.pack(raw), TIME, TIME)
        assertEquals(raw.toDomain(), SnapshotCodecs.debtRequest.unpack(snapshot).toDomain())
    }

    @Test
    fun keepsAccountFilterAndPageInKey() {
        val query = ReadQuery(ReadArea.STOCK, "lots", params = listOf("ALL", null, "q,x"), page = PageRequest(2, 0))
        val key = query.key(ACCOUNT)
        val differentFilter = query.copy(params = listOf("ALL", "", "q,x")).key(ACCOUNT)
        val differentSize = query.copy(page = PageRequest(5, 0)).key(ACCOUNT)
        val differentOffset = query.copy(page = PageRequest(2, 2)).key(ACCOUNT)
        assertEquals(key.queryKey, differentOffset.queryKey)
        assertEquals(2, differentOffset.offset)
        assertFalse(key.queryKey == differentFilter.queryKey)
        assertFalse(key.queryKey == differentSize.queryKey)
        assertFalse(key == query.key(ACCOUNT.copy(accountId = "other")))
    }

    private companion object {
        val TIME: Instant = Instant.parse("2026-12-15T12:15:30.123456789Z")
        val ACCOUNT = CacheAccount("local", "account")
        const val GROUP = "00000000-0000-0000-0000-000000000001"
        const val DEBTOR = "00000000-0000-0000-0000-000000000002"
        const val CREDITOR = "00000000-0000-0000-0000-000000000003"
    }
}
