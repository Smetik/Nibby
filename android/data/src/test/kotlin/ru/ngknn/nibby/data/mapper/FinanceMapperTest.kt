package ru.ngknn.nibby.data.mapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import ru.ngknn.nibby.data.remote.dto.BuyoutDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationResultDto
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.DebtOperationState

/** Проверяет сохранение сторон, сумм и связей долговых операций и выкупа */
internal class FinanceMapperTest {
    @Test
    fun mapsZeroBalanceAndKeepsAllocationOrder() {
        val result =
            wireJson
                .decodeFromString<DebtOperationResultDto>(
                    """
                    {
                      "operation":{"id":"$OP","groupId":"$GROUP","kind":"REPAYMENT","debtorUserId":"$DEBTOR",
                        "creditorUserId":"$CREDITOR","initiatorUserId":"$DEBTOR","amountMinor":5000000002,"state":"CONFIRMED",
                        "version":2,"createdAt":"$TIME","resolvedAt":"$TIME"},
                      "allocations":[
                        {"id":"$ALLOC1","chargeId":"$CHARGE1","debtOperationId":"$OP","amountMinor":5000000000,"position":1},
                        {"id":"$ALLOC2","chargeId":"$CHARGE2","debtOperationId":"$OP","amountMinor":2,"position":2}
                      ],
                      "balance":{"firstUserId":"$DEBTOR","secondUserId":"$CREDITOR","debtorUserId":null,"creditorUserId":null,"amountMinor":0},
                      "asOf":"$TIME"
                    }
                    """.trimIndent(),
                ).toDomain()

        assertEquals(DebtOperationState.CONFIRMED, result.operation.state)
        assertEquals(MoneyMinor(5_000_000_002), result.operation.amount)
        assertNull(result.balance.debtorUserId)
        assertNull(result.balance.creditorUserId)
        assertEquals(listOf(CHARGE1, CHARGE2), result.allocations.map { it.chargeId.value.toString() })
        assertEquals(listOf(5_000_000_000L, 2L), result.allocations.map { it.amount.value })
    }

    @Test
    fun checksCriticalBuyoutState() {
        val body =
            """
            {"id":"$OP","groupId":"$GROUP","sourcePeriodId":"$CHARGE1","sellerUserId":"$CREDITOR","buyerUserId":"$DEBTOR",
            "agreedQuantity":3,"priceMinor":5000000000,"newMode":"PERSONAL","participantUserIds":[],
            "state":"ACCEPTED","version":2,"transferId":null,"createdAt":"$TIME","updatedAt":"$TIME"}
            """.trimIndent()
        val buyout = wireJson.decodeFromString<BuyoutDto>(body).toDomain()
        assertEquals(BuyoutState.ACCEPTED, buyout.state)
        assertEquals(MoneyMinor(5_000_000_000), buyout.price)
        assertThrows(IllegalArgumentException::class.java) {
            wireJson.decodeFromString<BuyoutDto>(body.replace("ACCEPTED", "UNKNOWN")).toDomain()
        }
    }

    private companion object {
        const val TIME = "2026-12-15T12:00:00Z"
        const val GROUP = "00000000-0000-0000-0000-000000000001"
        const val OP = "00000000-0000-0000-0000-000000000002"
        const val DEBTOR = "00000000-0000-0000-0000-000000000003"
        const val CREDITOR = "00000000-0000-0000-0000-000000000004"
        const val ALLOC1 = "00000000-0000-0000-0000-000000000005"
        const val ALLOC2 = "00000000-0000-0000-0000-000000000006"
        const val CHARGE1 = "00000000-0000-0000-0000-000000000007"
        const val CHARGE2 = "00000000-0000-0000-0000-000000000008"
    }
}
