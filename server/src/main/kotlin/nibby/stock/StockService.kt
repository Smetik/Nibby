package nibby.stock

import kotlinx.serialization.json.*
import nibby.core.*
import nibby.finance.FinancialRules
import nibby.finance.Ledger
import java.math.BigInteger
import java.time.Instant
import java.util.UUID

private fun Tx.expectedPeriod(group: UUID, l: Lot, expected: UUID): Period {
    val current = currentPeriod(group, l.id)
    if (current == null || current.id != expected) fail(409, "PERIOD_CHANGED", "Период учёта изменился",
        obj("resourceId" to (current?.id ?: l.id), "currentQuantity" to (current?.remaining ?: 0L), "currentVersion" to l.version))
    return current
}

private fun Period.requireQuantity(q: Long) {
    if (q < 1 || q > remaining) fail(409, "INSUFFICIENT_STOCK", "Недостаточно продукта",
        obj("resourceId" to id, "currentQuantity" to remaining))
}

private fun Tx.stockEvent(group: UUID, actor: Member, l: Lot, op: Movement, kind: String,
                          eventId: UUID = UUID.randomUUID()) {
    val details = obj("type" to "STOCK", "operation" to op.snapshot(), "period" to periodJson(group, period(group, op.period)),
        "targetPeriod" to op.target?.let { periodJson(group, period(group, it)) }, "lotId" to l.id, "name" to l.name)
    event(group, actor.id, kind, "STOCK_OPERATION", op.id, details, op.quantity, op.cost, l.version,
        Math.incrementExact(l.version), listOfNotNull(l.id, op.period, op.cancelOf, op.target, op.buyout), op.reason, eventId)
}

private fun Tx.consumptionPortions(group: UUID, actor: Member, p: Period, quantity: Long): List<Portion> {
    if (p.mode == "PERSONAL" && p.ownerUser != actor.userId) fail(403, "FORBIDDEN", "Личный продукт может списать владелец")
    p.requireQuantity(quantity)
    return allocate(availableSlices(group, p.id), quantity)
}

private data class ConsumptionQuote(val cost: Long, val before: Long, val after: Long)

private fun Tx.consumptionQuote(group: UUID, actor: Member, p: Period, cost: Long): ConsumptionQuote {
    val owner = p.ownerUser
    if (p.mode != "BY_CONSUMPTION" || owner == null || owner == actor.userId) return ConsumptionQuote(cost, 0, 0)
    val balance = Ledger.balance(this, group, actor.userId, owner)
    val before = if (balance.debtor == actor.userId) balance.amount else -balance.amount
    val after = FinancialRules.minor(BigInteger.valueOf(before).add(BigInteger.valueOf(cost)))
    return ConsumptionQuote(cost, before, after)
}

internal fun Tx.previewConsumption(group: UUID, actor: Member, lotId: UUID, expected: UUID, quantity: Long): JsonObject {
    val lot = lot(group, lotId)
    val period = expectedPeriod(group, lot, expected)
    val portions = consumptionPortions(group, actor, period, quantity)
    val quote = consumptionQuote(group, actor, period, portions.sumOf { it.cost })
    return obj("periodId" to period.id, "quantity" to quantity, "costMinor" to quote.cost,
        "balanceBeforeMinor" to quote.before, "balanceAfterMinor" to quote.after)
}

internal fun Tx.consume(group: UUID, actor: Member, lotId: UUID, input: JsonObject): JsonObject {
    val l = lot(group, lotId)
    val p = expectedPeriod(group, l, input.uuid("periodId"))
    val quantity = input.number("quantity", 1)
    val portions = consumptionPortions(group, actor, p, quantity)
    if ("expectedCostMinor" in input || "expectedBalanceAfterMinor" in input) {
        val expectedCost = input.number("expectedCostMinor", 0)
        val expectedBalance = input.number("expectedBalanceAfterMinor", Long.MIN_VALUE)
        val quote = consumptionQuote(group, actor, p, portions.sumOf { it.cost })
        if (quote.cost != expectedCost || quote.after != expectedBalance) {
            fail(409, "VERSION_CONFLICT", "Изменились условия потребления",
                obj("resourceId" to l.id, "currentVersion" to l.version))
        }
    }
    val op = addMovement(group, actor.id, p.id, "CONSUME", quantity, portions.sumOf { it.cost })
    usePortions(group, op, portions)
    val charge = if (p.mode == "BY_CONSUMPTION")
        Ledger.addCharge(this, group, p.id, op.id, actor.id, requireNotNull(p.owner), op.cost) else null
    bumpLot(group, l.id)
    stockEvent(group, actor, l, op, "RECORD_CONSUMPTION")
    val consumption = obj("id" to op.id, "periodId" to p.id, "authorUserId" to actor.userId,
        "quantity" to quantity, "costMinor" to op.cost, "createdAt" to op.time, "cancellationId" to null)
    return obj("consumption" to consumption, "period" to periodJson(group, period(group, p.id)),
        "charges" to listOfNotNull(charge), "asOf" to Instant.now())
}

private fun Tx.cancellationResponse(group: UUID, op: Movement): JsonObject {
    val (eventId, snapshot) = query("""SELECT id,payload->'details'->'period' AS period FROM history_events
        WHERE group_id=? AND kind='CANCEL_CONSUMPTION' AND resource_id=?""", group, op.id) {
        it.id("id") to Json.parseToJsonElement(it.getString("period"))
    }.single()
    val charges = query("SELECT id FROM charges WHERE group_id=? AND voided_by_event_id=? ORDER BY sequence", group, eventId) { it.id("id") }
    val offsets = query("SELECT id FROM offset_allocations WHERE group_id=? AND reversed_by_event_id=? ORDER BY sequence", group, eventId) { it.id("id") }
    val cancellation = obj("id" to op.id, "consumptionId" to op.cancelOf, "authorUserId" to op.authorUser,
        "reason" to op.reason, "quantity" to op.quantity, "costMinor" to op.cost, "createdAt" to op.time)
    return obj("cancellation" to cancellation, "period" to snapshot, "voidedChargeIds" to charges, "reversedOffsetIds" to offsets,
        "asOf" to op.time)
}

internal fun Tx.cancelConsumption(group: UUID, actor: Member, consumptionId: UUID, input: JsonObject): Reply {
    val reason = input.str("reason", 1, 500)
    if (reason.isBlank()) invalid("Укажите причину отмены")
    val original = movement(group, consumptionId)
    if (original.kind != "CONSUME") notFound()
    if (original.authorUser != actor.userId) fail(403, "FORBIDDEN", "Отменить списание может только автор")
    original.cancellation?.let { return Reply(200, cancellationResponse(group, movement(group, it))) }
    val p = period(group, original.period)
    val transferred = query("""SELECT EXISTS(SELECT 1 FROM stock_operations WHERE group_id=? AND period_id=?
        AND kind IN ('GIVE_TO_GROUP','BUYOUT'))""", group, p.id) { it.getBoolean(1) }.single()
    if (p.state != "ACTIVE" || transferred) fail(409, "CANCELLATION_FORBIDDEN", "Период потребления уже закрыт")
    requireStockOwnerForIncrease(group, p)
    val l = lot(group, p.lot)
    val eventId = UUID.randomUUID()
    Ledger.voidConsumption(this, group, consumptionId, eventId)
    val op = addMovement(group, actor.id, p.id, "CANCEL", original.quantity, original.cost, reason, cancelOf = consumptionId)
    val parts = query("""SELECT id,quantity,cost_minor FROM stock_cost_allocations
        WHERE group_id=? AND operation_id=? ORDER BY position""", group, consumptionId) {
        Triple(it.id("id"), it.getLong("quantity"), it.getLong("cost_minor"))
    }
    for ((id, quantity, cost) in parts) addSlice(group, p.id, quantity, cost, id)
    exec("UPDATE lot_periods SET remaining_quantity=remaining_quantity+? WHERE group_id=? AND id=?", original.quantity, group, p.id)
    bumpLot(group, l.id)
    stockEvent(group, actor, l, op, "CANCEL_CONSUMPTION", eventId)
    return Reply(201, cancellationResponse(group, op), "/api/v1/groups/$group/history?lotId=${l.id}")
}

private fun Tx.withdraw(group: UUID, actor: Member, l: Lot, p: Period, kind: String, quantity: Long,
                        reason: String?, buyer: UUID? = null, mode: String? = null, price: Long = 0,
                        users: List<UUID> = emptyList(), buyout: UUID? = null): Movement {
    p.requireQuantity(quantity)
    val portions = allocate(availableSlices(group, p.id), quantity)
    val transfer = kind == "BUYOUT" || kind == "GIVE_TO_GROUP"
    // закрываем старый период до вставки нового
    val target = if (transfer) {
        check(quantity == p.remaining)
        exec("UPDATE lot_periods SET state='CLOSED',remaining_quantity=0,closed_at=clock_timestamp() WHERE group_id=? AND id=?", group, p.id)
        openPeriod(group, l.id, buyer, mode, quantity, price, users)
    } else null
    val op = addMovement(group, actor.id, p.id, kind, quantity, portions.sumOf { it.cost }, reason, target = target, buyout = buyout)
    usePortions(group, op, portions, decrementPeriod = !transfer)
    bumpLot(group, l.id)
    stockEvent(group, actor, l, op, kind)
    return op
}

internal fun Tx.dispose(group: UUID, actor: Member, lotId: UUID, input: JsonObject): JsonObject {
    val l = lot(group, lotId)
    val p = expectedPeriod(group, l, input.uuid("periodId"))
    val kind = input.str("kind")
    if (kind !in setOf("DISCARD", "TAKE", "GIVE_TO_GROUP")) invalid("Неизвестный вид распоряжения")
    if ((kind == "DISCARD") != input.containsKey("quantity")) invalid("Проверьте количество для выбранного действия")
    if (p.ownerUser != actor.userId && !(kind == "DISCARD" && p.ownerUser == null && l.payerUser == actor.userId))
        fail(403, "FORBIDDEN", "Нет права распоряжаться этим остатком")
    val reason = if ("reason" in input) input.str("reason", 0, 500) else null
    val quantity = if (kind == "DISCARD") input.number("quantity", 1) else p.remaining
    val op = withdraw(group, actor, l, p, kind, quantity, reason)
    val disposition = obj("id" to op.id, "periodId" to p.id, "authorUserId" to actor.userId,
        "kind" to kind, "quantity" to quantity, "costMinor" to op.cost, "reason" to reason, "createdAt" to op.time)
    return obj("disposition" to disposition, "period" to periodJson(group, period(group, op.target ?: p.id)),
        "transfer" to op.target?.let { obj("id" to op.id, "sourcePeriodId" to p.id, "targetPeriodId" to it) },
        "asOf" to op.time)
}

fun Tx.takeMemberStock(group: UUID, actor: Member, memberId: UUID) {
    val owned = query("""SELECT id FROM lot_periods WHERE group_id=? AND owner_membership_id=?
        AND state='ACTIVE' AND remaining_quantity>0 ORDER BY opened_at,id""", group, memberId) { it.id("id") }
    for (periodId in owned) {
        val p = period(group, periodId)
        withdraw(group, actor, lot(group, p.lot), p, "TAKE", p.remaining, "Исключение участника")
    }
}

fun Tx.transferBuyout(group: UUID, actor: Member, periodId: UUID, agreedQuantity: Long, buyerMembershipId: UUID,
                      priceMinor: Long, mode: String, participantUserIds: List<UUID>, buyoutId: UUID): JsonObject {
    val p = period(group, periodId)
    if (p.state != "ACTIVE" || p.ownerUser != actor.userId || p.remaining != agreedQuantity || agreedQuantity <= 0)
        fail(409, "STALE_REQUEST", "Условия выкупа изменились")
    withdraw(group, actor, lot(group, p.lot), p, "BUYOUT", agreedQuantity, null,
        buyerMembershipId, mode, priceMinor, participantUserIds, buyoutId)
    return buyoutResult(group, buyoutId)
}

fun Tx.buyoutResult(group: UUID, buyoutId: UUID): JsonObject {
    val (opId, target) = query("""SELECT o.id,e.payload->'details'->'targetPeriod' AS target FROM stock_operations o
        JOIN history_events e ON e.group_id=o.group_id AND e.resource_id=o.id AND e.kind='BUYOUT'
        AND e.resource_type='STOCK_OPERATION' WHERE o.group_id=? AND o.buyout_request_id=?""", group, buyoutId) {
        it.id("id") to Json.parseToJsonElement(it.getString("target")).jsonObject
    }.single()
    val op = movement(group, opId)
    val transfer = obj("id" to op.id, "sourcePeriodId" to op.period, "targetPeriodId" to op.target,
        "buyoutId" to buyoutId, "kind" to op.kind, "quantity" to op.quantity, "sourceCostMinor" to op.cost,
        "priceMinor" to target.getValue("baseCostMinor"), "createdAt" to op.time)
    return obj("transfer" to transfer, "period" to target)
}
