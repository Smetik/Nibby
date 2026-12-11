package nibby.stock

import kotlinx.serialization.json.JsonObject
import nibby.core.Paging
import nibby.core.Tx
import nibby.core.fail
import nibby.core.obj
import java.sql.ResultSet
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

internal data class Lot(
    val id: UUID, val group: UUID, val name: String, val unit: String, val barcode: String?,
    val quantity: Long, val cost: Long, val date: LocalDate, val payer: UUID, val payerUser: UUID,
    val authorUser: UUID, val state: String, val version: Long, val createdAt: Instant
)

internal data class Period(
    val id: UUID, val lot: UUID, val owner: UUID?, val ownerUser: UUID?, val mode: String?,
    val baseQuantity: Long, val baseCost: Long, val remaining: Long, val state: String,
    val openedAt: Instant, val closedAt: Instant?
)

internal data class Movement(
    val id: UUID, val period: UUID, val kind: String, val actor: UUID, val authorUser: UUID,
    val quantity: Long, val cost: Long, val reason: String?, val cancelOf: UUID?, val target: UUID?,
    val buyout: UUID?, val cancellation: UUID?, val time: Instant
) {
    fun snapshot() = obj(
        "id" to id, "periodId" to period, "kind" to kind, "authorUserId" to authorUser,
        "quantity" to quantity, "costMinor" to cost, "reason" to reason, "cancelOfId" to cancelOf,
        "targetPeriodId" to target, "buyoutId" to buyout, "cancellationId" to cancellation, "createdAt" to time
    )
}

internal fun ResultSet.id(column: String): UUID = getObject(column, UUID::class.java)
private fun ResultSet.optionalId(column: String): UUID? = getObject(column, UUID::class.java)

private const val lotSelect = """SELECT l.*, payer.user_id AS payer_user, author.user_id AS author_user
       FROM purchase_lots l
       JOIN memberships payer ON payer.group_id=l.group_id AND payer.id=l.payer_membership_id
       JOIN memberships author ON author.group_id=l.group_id AND author.id=l.author_membership_id"""

private fun mapLot(r: ResultSet) = Lot(
    r.id("id"), r.id("group_id"), r.getString("product_name"), r.getString("unit"), r.getString("barcode"),
    r.getLong("initial_quantity"), r.getLong("initial_cost_minor"), r.getDate("purchase_date").toLocalDate(),
    r.id("payer_membership_id"), r.id("payer_user"), r.id("author_user"), r.getString("state"),
    r.getLong("version"), r.getTimestamp("created_at").toInstant()
)

internal fun Tx.lot(group: UUID, lot: UUID): Lot =
    query("$lotSelect WHERE l.group_id=? AND l.id=?", group, lot, map = ::mapLot)
        .singleOrNull() ?: fail(404, "NOT_FOUND", "Покупка не найдена")

internal fun Tx.requireStockOwnerForIncrease(group: UUID, period: Period) {
    val owner = period.owner ?: return
    if (query("SELECT state FROM memberships WHERE group_id=? AND id=?", group, owner) { it.getString(1) }.single() != "ACTIVE")
        fail(409, "FORMER_MEMBER_RESTORATION", "Корректировка восстановит остаток выбывшего владельца.")
}

private const val periods = """SELECT p.*, m.user_id AS owner_user FROM lot_periods p
    LEFT JOIN memberships m ON m.group_id=p.group_id AND m.id=p.owner_membership_id WHERE p.group_id=?"""

private fun mapPeriod(r: ResultSet) = Period(
    r.id("id"), r.id("lot_id"), r.optionalId("owner_membership_id"), r.optionalId("owner_user"),
    r.getString("mode"), r.getLong("base_quantity"), r.getLong("base_cost_minor"), r.getLong("remaining_quantity"),
    r.getString("state"), r.getTimestamp("opened_at").toInstant(), r.getTimestamp("closed_at")?.toInstant()
)

internal fun Tx.period(group: UUID, id: UUID) =
    query("$periods AND p.id=?", group, id, map = ::mapPeriod).singleOrNull()
        ?: fail(404, "NOT_FOUND", "Период не найден")

internal fun Tx.currentPeriod(group: UUID, lot: UUID) =
    query("$periods AND p.lot_id=? AND p.state='ACTIVE'", group, lot, map = ::mapPeriod).singleOrNull()

internal fun Tx.periodJson(group: UUID, p: Period): JsonObject = periodSnapshots(group, listOf(p)).getValue(p.id)

private fun Tx.periodSnapshots(group: UUID, periods: List<Period>): Map<UUID, JsonObject> {
    if (periods.isEmpty()) return emptyMap()
    val ids = periods.map { it.id }
    val placeholders = ids.joinToString { "?" }
    val costs = query("""SELECT period_id,sum(base_cost_minor-used_cost_minor) FROM valuation_slices
        WHERE group_id=? AND period_id IN ($placeholders) AND retired_by_event_id IS NULL GROUP BY period_id""",
        group, *ids.toTypedArray()) { it.id("period_id") to it.getLong(2) }.toMap()
    val shares = query("""SELECT s.period_id, m.user_id, s.share_minor, s.rounding_order FROM split_participants s
        JOIN memberships m ON m.group_id=s.group_id AND m.id=s.membership_id
        WHERE s.group_id=? AND s.period_id IN ($placeholders) ORDER BY s.rounding_order""", group, *ids.toTypedArray()) {
        it.id("period_id") to obj("userId" to it.id("user_id"), "amountMinor" to it.getLong("share_minor"),
            "roundingOrder" to it.getInt("rounding_order"))
    }.groupBy({ it.first }, { it.second })
    return periods.associate { p ->
        p.id to obj("id" to p.id, "lotId" to p.lot, "ownerKind" to if (p.owner == null) "GROUP" else "USER",
            "ownerUserId" to p.ownerUser, "mode" to p.mode, "baseQuantity" to p.baseQuantity,
            "baseCostMinor" to p.baseCost, "remainingQuantity" to p.remaining, "remainingCostMinor" to (costs[p.id] ?: 0L),
            "state" to p.state, "openedAt" to p.openedAt, "closedAt" to p.closedAt, "shares" to shares[p.id].orEmpty())
    }
}

internal fun Tx.lotJson(l: Lot) = lotSnapshot(l, currentPeriod(l.group, l.id)?.let { periodJson(l.group, it) })

private fun lotSnapshot(l: Lot, currentPeriod: JsonObject?) = obj(
    "id" to l.id, "groupId" to l.group, "name" to l.name, "unit" to l.unit, "barcode" to l.barcode,
    "initialQuantity" to l.quantity, "initialCostMinor" to l.cost, "purchaseDate" to l.date,
    "payerUserId" to l.payerUser, "authorUserId" to l.authorUser, "state" to l.state, "version" to l.version,
    "currentPeriod" to currentPeriod, "createdAt" to l.createdAt
)

internal fun Tx.listStock(group: UUID, page: Paging, stock: String, name: String?,
                          owner: String?, ownerId: UUID?, mode: String?): JsonObject {
    val lots = query("""$lotSelect
        LEFT JOIN lot_periods p ON p.group_id=l.group_id AND p.lot_id=l.id AND p.state='ACTIVE'
        LEFT JOIN memberships m ON m.group_id=p.group_id AND m.id=p.owner_membership_id
        WHERE l.group_id=? AND (?='ALL' OR (l.state='ACTIVE' AND p.remaining_quantity>0))
          AND (?::text IS NULL OR strpos(lower(l.product_name), lower(?))>0)
          AND (?::text IS NULL OR (p.id IS NOT NULL AND ?=CASE WHEN m.id IS NULL THEN 'GROUP' ELSE 'USER' END))
          AND (?::uuid IS NULL OR m.user_id=?) AND (?::text IS NULL OR p.mode=?)
        ORDER BY l.created_at,l.id LIMIT ? OFFSET ?""",
        group, stock, name, name, owner, owner, ownerId, ownerId, mode, mode, page.limit + 1, page.offset, map = ::mapLot)
    if (lots.isEmpty()) return page.page(emptyList())
    val ids = lots.map { it.id }.toTypedArray()
    val current = query("$periods AND p.state='ACTIVE' AND p.lot_id IN (${ids.joinToString { "?" }})",
        group, *ids, map = ::mapPeriod)
    val snapshots = periodSnapshots(group, current)
    val byLot = current.associate { it.lot to snapshots.getValue(it.id) }
    return page.page(lots.map { lotSnapshot(it, byLot[it.id]) })
}

internal fun Tx.availableSlices(group: UUID, period: UUID) = query(
    """SELECT id,base_quantity,base_cost_minor,used_quantity,used_cost_minor FROM valuation_slices
       WHERE group_id=? AND period_id=? AND retired_by_event_id IS NULL AND used_quantity<base_quantity
       ORDER BY (restored_from_allocation_id IS NULL),sequence""", group, period
) { Slice(it.id("id"), it.getLong(2), it.getLong(3), it.getLong(4), it.getLong(5)) }

internal fun Tx.addSlice(group: UUID, period: UUID, quantity: Long, cost: Long, restoredFrom: UUID? = null) {
    exec("""INSERT INTO valuation_slices(id,group_id,period_id,base_quantity,base_cost_minor,restored_from_allocation_id,sequence)
        VALUES(?,?,?,?,?,?,?)""", UUID.randomUUID(), group, period, quantity, cost, restoredFrom, nextSequence(group))
}

internal fun Tx.movement(group: UUID, id: UUID): Movement = query(
    """SELECT op.*, author.user_id, cancel.id AS cancellation FROM stock_operations op
       JOIN memberships author ON author.group_id=op.group_id AND author.id=op.author_membership_id
       LEFT JOIN stock_operations cancel ON cancel.group_id=op.group_id AND cancel.cancel_of_id=op.id
       WHERE op.group_id=? AND op.id=?""", group, id
) { r ->
    Movement(id, r.id("period_id"), r.getString("kind"), r.id("author_membership_id"), r.id("user_id"),
        r.getLong("quantity"), r.getLong("cost_minor"), r.getString("reason"), r.optionalId("cancel_of_id"),
        r.optionalId("target_period_id"), r.optionalId("buyout_request_id"), r.optionalId("cancellation"),
        r.getTimestamp("created_at").toInstant())
}.singleOrNull() ?: fail(404, "NOT_FOUND", "Операция не найдена")

internal fun Tx.addMovement(group: UUID, actor: UUID, period: UUID, kind: String, quantity: Long, cost: Long,
                            reason: String? = null, cancelOf: UUID? = null, target: UUID? = null, buyout: UUID? = null): Movement {
    val id = UUID.randomUUID()
    exec("""INSERT INTO stock_operations(id,group_id,period_id,kind,author_membership_id,quantity,cost_minor,
        reason,cancel_of_id,target_period_id,buyout_request_id,sequence) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)""",
        id, group, period, kind, actor, quantity, cost, reason, cancelOf, target, buyout, nextSequence(group))
    return movement(group, id)
}

internal fun Tx.usePortions(group: UUID, op: Movement, portions: List<Portion>, decrementPeriod: Boolean = true) {
    for ((index, portion) in portions.withIndex()) {
        exec("""UPDATE valuation_slices SET used_quantity=used_quantity+?,used_cost_minor=used_cost_minor+?
            WHERE group_id=? AND id=?""", portion.quantity, portion.cost, group, portion.slice)
        exec("""INSERT INTO stock_cost_allocations(id,group_id,operation_id,slice_id,quantity,cost_minor,position)
            VALUES(?,?,?,?,?,?,?)""", UUID.randomUUID(), group, op.id, portion.slice, portion.quantity, portion.cost, index)
    }
    if (decrementPeriod) exec("UPDATE lot_periods SET remaining_quantity=remaining_quantity-? WHERE group_id=? AND id=?", op.quantity, group, op.period)
}

internal fun Tx.bumpLot(group: UUID, lot: UUID) {
    exec("UPDATE purchase_lots SET version=version+1 WHERE group_id=? AND id=?", group, lot)
}
