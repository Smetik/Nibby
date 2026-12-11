package nibby.finance

import nibby.core.ApiError
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.util.UUID

internal class FinancialRulesTest {
    private val a = UUID(0, 1)
    private val b = UUID(0, 2)
    private val c = UUID(0, 3)
    private val d = UUID(0, 4)

    @Test fun repaymentCoversOldestChargeAndOnlyPartOfSecond() {
        val split = FinancialRules.settle(50, listOf(Due(a, 33), Due(b, 33), Due(c, 34)))
        assertEquals(listOf(Due(a, 33), Due(b, 17)), split)
    }

    @Test fun nextForgivenessContinuesFromRemainingSecondCharge() {
        val split = FinancialRules.settle(20, listOf(Due(b, 16), Due(c, 34)))
        assertEquals(listOf(Due(b, 16), Due(c, 4)), split)
    }

    @Test fun settlementNeverSilentlyReducesInsufficientAmount() {
        assertThrows(IllegalStateException::class.java) { FinancialRules.settle(51, listOf(Due(a, 50))) }
    }

    @Test fun oppositeSixtyLinksToTwoOriginalCharges() {
        assertEquals(listOf(Match(a, d, 33), Match(b, d, 27)),
            FinancialRules.offsets(listOf(Due(a, 33), Due(b, 33), Due(c, 34)), listOf(Due(d, 60))))
    }

    @Test fun fifoReconciliationPreservesIdentifiersOnBothSides() {
        assertEquals(listOf(Match(a, c, 10), Match(a, d, 15), Match(b, d, 5)),
            FinancialRules.offsets(listOf(Due(a, 25), Due(b, 5)), listOf(Due(c, 10), Due(d, 20))))
    }

    @Test fun maximumAmountsAreNeverAddedAcrossUnrelatedCharges() {
        val max = Long.MAX_VALUE
        assertEquals(listOf(Match(a, c, max), Match(b, d, max)),
            FinancialRules.offsets(listOf(Due(a,max), Due(b,max)), listOf(Due(c,max), Due(d,max))))
    }

    @Test fun overflowingPairAmountRaisesDomainError() {
        val e = assertThrows(ApiError::class.java) { FinancialRules.minor(BigInteger.valueOf(Long.MAX_VALUE) + BigInteger.ONE) }
        assertEquals(422, e.reply.status)
        assertEquals("INTEGER_OVERFLOW", e.reply.body!!.jsonObject.getValue("code").jsonPrimitive.content)
    }

    @Test fun creditorCanForgiveImmediately() {
        assertEquals("CONFIRMED", FinancialRules.initialState("FORGIVENESS", b, a, b))
    }

    @Test fun debtorRequestsDoNotReduceDebtBeforeAcceptance() {
        for (kind in listOf("FORGIVENESS", "REPAYMENT"))
            assertEquals("PENDING", FinancialRules.initialState(kind, a, a, b))
    }

    @Test fun creditorCannotReportRepaymentForDebtor() {
        assertEquals(403, assertThrows(ApiError::class.java) {
            FinancialRules.initialState("REPAYMENT", b, a, b)
        }.reply.status)
    }

    @Test fun thirdPartyCannotForgiveSomeoneElsesDebt() {
        assertEquals(403, assertThrows(ApiError::class.java) {
            FinancialRules.initialState("FORGIVENESS", c, a, b)
        }.reply.status)
    }

    @Test fun changedDebtRejectsRepaymentAndMakesForgivenessStale() {
        assertEquals("REJECTED", FinancialRules.decision("REPAYMENT", true, 33, 32))
        assertEquals("STALE", FinancialRules.decision("FORGIVENESS", true, 33, 32))
    }

    @Test fun rejectionAndExactRepaymentHaveDifferentStates() {
        assertEquals("CONFIRMED", FinancialRules.decision("REPAYMENT", true, 33, 33))
        assertEquals("REJECTED", FinancialRules.decision("REPAYMENT", false, 33, 33))
    }
}
