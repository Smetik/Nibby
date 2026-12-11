package nibby.stock

import java.util.UUID

internal data class Slice(val id: UUID, val quantity: Long, val cost: Long, val used: Long, val usedCost: Long)

internal data class Portion(val slice: UUID, val quantity: Long, val cost: Long)

internal fun allocate(orderedSlices: List<Slice>, requested: Long): List<Portion> {
    require(requested > 0)
    var left = requested
    val portions = mutableListOf<Portion>()
    for (slice in orderedSlices) {
        if (left == 0L) break
        val quantity = minOf(left, slice.quantity - slice.used)
        if (quantity == 0L) continue
        val usedAfter = slice.used + quantity
        val after = (slice.cost.toBigInteger() * usedAfter.toBigInteger() / slice.quantity.toBigInteger()).longValueExact()
        portions += Portion(slice.id, quantity, after - slice.usedCost)
        left -= quantity
    }
    check(left == 0L) { "Недостаточно сохранённых стоимостных частей" }
    return portions
}

internal data class QueueMember(val id: UUID, val order: Long)

internal data class Distribution(val shares: List<Pair<QueueMember, Long>>, val next: Long)


internal fun distribute(cost: Long, selected: List<QueueMember>, next: Long): Distribution {
    require(cost >= 0 && selected.isNotEmpty())
    val ordered = selected.sortedWith(compareBy<QueueMember> { it.order < next }.thenBy { it.order })
    val base = cost / selected.size
    val extra = (cost % selected.size).toInt()
    val shares = ordered.mapIndexed { index, member -> member to (base + if (index < extra) 1L else 0L) }
    val cursor = if (extra == 0) next else Math.incrementExact(ordered[extra - 1].order)
    return Distribution(shares, cursor)
}
