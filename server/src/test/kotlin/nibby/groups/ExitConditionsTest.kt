package nibby.groups

import nibby.core.obj
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ExitConditionsTest {
    @Test
    fun pendingRequestsAloneDoNotBlockLeave() {
        val conditions = ExitConditions(emptyList(), emptyList(), false, 2)
        assertNull(conditions.blocker())
    }

    @Test
    fun outgoingAndIncomingDebtToDifferentMembersCannotCancelEachOther() {
        val pairs = listOf(obj("amountMinor" to 125), obj("amountMinor" to 125))
        assertEquals("DEBTS_NOT_SETTLED", ExitConditions(pairs, emptyList(), false, 0).blocker())
    }

    @Test
    fun anOwnedRemainderRequiresDisposition() {
        val stock = listOf(obj("remainingQuantity" to 1))
        assertEquals("STOCK_NOT_RESOLVED", ExitConditions(emptyList(), stock, false, 0).blocker())
    }

    @Test
    fun administrationMustBeTransferredBeforeLeaving() {
        assertEquals("ADMIN_TRANSFER_REQUIRED", ExitConditions(emptyList(), emptyList(), true, 0).blocker())
    }
}
