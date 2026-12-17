package ru.ngknn.nibby.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.presentation.navigation.groupIdOrNull
import ru.ngknn.nibby.presentation.stock.canConsume

class ScenarioInputTest {
    @Test
    fun acceptsCanonicalGroupKeyAndRejectsShortOrInvalidKey() {
        assertEquals(
            firstGroup.id,
            firstGroup.id.value
                .toString()
                .groupIdOrNull(),
        )
        assertNull("1-1-1-1-1".groupIdOrNull())
        assertNull("not-a-group".groupIdOrNull())
    }

    @Test
    fun distinguishesOwnerFromOtherMemberAndUnauthenticatedUser() {
        val period = requireNotNull(lot(4).currentPeriod)
        assertTrue(period.canConsume(account.id))
        assertFalse(period.canConsume(null))
        val other = UserId(secondGroup.id.value)
        assertFalse(period.canConsume(other))
    }
}
