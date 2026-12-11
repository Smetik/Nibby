package nibby.stock

import java.util.UUID
import kotlin.test.assertEquals
import org.junit.jupiter.api.Test

class StockMathTest {
    @Test
    fun splitRestoredValueUsesItsOwnRemainderBeforeOriginalStock() {
        val restored = Slice(UUID.randomUUID(), 3, 5, 0, 0)
        val original = Slice(UUID.randomUUID(), 7, 11, 5, 7)
        assertEquals(listOf(Portion(restored.id, 1, 1)), allocate(listOf(restored, original), 1))
        val remaining = restored.copy(used = 1, usedCost = 1)
        assertEquals(listOf(Portion(restored.id, 2, 4), Portion(original.id, 1, 2)),
            allocate(listOf(remaining, original), 3))
    }

    @Test
    fun cumulativeProductCanExceedLongWhileFinalCostFits() {
        val slice = Slice(UUID.randomUUID(), Long.MAX_VALUE, Long.MAX_VALUE, 0, 0)
        assertEquals(listOf(Portion(slice.id, Long.MAX_VALUE, Long.MAX_VALUE)),
            allocate(listOf(slice), Long.MAX_VALUE))
    }

    @Test
    fun groupCursorSkipsUnselectedMembersAndWraps() {
        val members = (1L..4L).map { QueueMember(UUID.randomUUID(), it) }
        val first = distribute(1, listOf(members[0], members[2]), next = 2)
        assertEquals(listOf(members[2] to 1L, members[0] to 0L), first.shares)
        val second = distribute(1, listOf(members[1], members[0]), first.next)
        assertEquals(listOf(members[0] to 1L, members[1] to 0L), second.shares)
    }
}
