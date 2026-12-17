package nibby.stock

import kotlinx.serialization.json.*
import nibby.core.*
import nibby.finance.Ledger
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

internal data class Terms(val quantity: Long, val cost: Long, val mode: String, val users: List<UUID>)

internal fun invalid(message: String): Nothing = fail(422, "VALIDATION_ERROR", message)

internal fun stockUuid(value: String): UUID = try {
    UUID.fromString(value).also { if (!it.toString().equals(value, ignoreCase = true)) invalid("Некорректный UUID") }
} catch (_: IllegalArgumentException) {
    invalid("Некорректный UUID")
}

private fun JsonObject.date(): LocalDate = try {
    LocalDate.parse(str("purchaseDate", 10, 10))
} catch (_: DateTimeParseException) {
    invalid("Некорректная дата покупки")
}

private fun JsonObject.barcode(): String? {
    if (this["barcode"] == null || this["barcode"] == JsonNull) return null
    return str("barcode", 8, 14).also { if (!it.matches(Regex("[0-9]{8,14}"))) invalid("Некорректный штрихкод") }
}

private fun JsonObject.terms(): Terms {
    val mode = str("mode")
    if (mode !in setOf("PERSONAL", "EQUAL", "BY_CONSUMPTION")) invalid("Неизвестный режим")
    if ((mode == "EQUAL") != containsKey("participantUserIds")) invalid("Проверьте участников распределения")
    val users = if (mode == "EQUAL") {
        val array = this["participantUserIds"] as? JsonArray ?: invalid("Ожидается список участников")
        array.map {
            val user = it as? JsonPrimitive ?: invalid("Некорректный участник")
            if (!user.isString) invalid("Некорректный участник")
            stockUuid(user.content)
        }.also { if (it.isEmpty() || it.size != it.toSet().size) invalid("Участники должны быть уникальными") }
    } else emptyList()
    return Terms(number("quantity", 1), number("totalCostMinor", 0), mode, users)
}

private fun Tx.initializeValue(group: UUID, period: UUID, payer: UUID?, quantity: Long, cost: Long,
                               mode: String?, users: List<UUID>) {
    addSlice(group, period, quantity, cost)
    if (mode != "EQUAL") return
    val members = query("SELECT id,user_id,queue_order FROM memberships WHERE group_id=? AND state='ACTIVE'", group) {
        it.id("user_id") to QueueMember(it.id("id"), it.getLong("queue_order"))
    }.toMap()
    val selected = users.map { members[it] ?: invalid("Выбранный участник вышел из группы") }
    val cursor = query("SELECT next_queue_order FROM households WHERE id=?", group) { it.getLong(1) }.single()
    val split = distribute(cost, selected, cursor)
    for ((index, share) in split.shares.withIndex()) {
        val (member, amount) = share
        exec("""INSERT INTO split_participants(group_id,period_id,membership_id,share_minor,rounding_order)
            VALUES(?,?,?,?,?)""", group, period, member.id, amount, index)
        Ledger.addCharge(this, group, period, null, member.id, requireNotNull(payer), amount)
    }
    if (split.next != cursor) exec("UPDATE households SET next_queue_order=? WHERE id=?", split.next, group)
}

internal fun Tx.openPeriod(group: UUID, lot: UUID, owner: UUID?, mode: String?, quantity: Long,
                           cost: Long, users: List<UUID>): UUID {
    val id = UUID.randomUUID()
    exec("""INSERT INTO lot_periods(id,group_id,lot_id,owner_membership_id,mode,base_quantity,base_cost_minor,remaining_quantity,state)
        VALUES(?,?,?,?,?,?,?,?,'ACTIVE')""", id, group, lot, owner, mode, quantity, cost, quantity)
    initializeValue(group, id, owner, quantity, cost, mode, users)
    return id
}

private fun Tx.purchaseEvent(actor: Member, l: Lot, kind: String, previous: JsonObject?,
                             id: UUID = UUID.randomUUID()): JsonObject {
    val purchase = lotJson(l)
    event(l.group, actor.id, kind, "PURCHASE", l.id, obj("type" to "PURCHASE", "purchase" to purchase, "previous" to previous),
        quantity = l.quantity, amountMinor = l.cost, beforeVersion = previous?.let { l.version - 1 },
        afterVersion = l.version, id = id)
    return purchase
}

internal fun Tx.createPurchase(group: UUID, actor: Member, input: JsonObject): JsonObject {
    val name = input.str("name", 1, 160)
    if (name.isBlank()) invalid("Укажите название покупки")
    val unit = input.str("unit")
    if (unit !in setOf("G", "ML", "PCS")) invalid("Неизвестная единица измерения")
    val terms = input.terms()
    val payer = query("SELECT id FROM memberships WHERE group_id=? AND user_id=? AND state='ACTIVE'",
        group, input.uuid("payerUserId")) { it.id("id") }.singleOrNull() ?: invalid("Плательщик не состоит в группе")
    val lotId = UUID.randomUUID()
    exec("""INSERT INTO purchase_lots(id,group_id,product_name,unit,barcode,payer_membership_id,author_membership_id,
        initial_quantity,initial_cost_minor,purchase_date,state) VALUES(?,?,?,?,?,?,?,?,?,?,'ACTIVE')""",
        lotId, group, name, unit, input.barcode(), payer, actor.id, terms.quantity, terms.cost, input.date())
    openPeriod(group, lotId, payer, terms.mode, terms.quantity, terms.cost, terms.users)
    return purchaseEvent(actor, lot(group, lotId), "CREATE_PURCHASE", null)
}

private fun Tx.requireEditable(group: UUID, period: Period, deletion: Boolean) {
    val moved = query("""SELECT EXISTS(SELECT 1 FROM stock_operations o JOIN lot_periods p
        ON o.group_id=p.group_id AND o.period_id=p.id WHERE o.group_id=? AND p.lot_id=?)""", group, period.lot) {
        it.getBoolean(1)
    }.single()
    if (moved || Ledger.hasSettlements(this, group, period.id))
        fail(409, if (deletion) "DELETE_FORBIDDEN" else "EDIT_FORBIDDEN", "По покупке уже проведены операции")
}

private fun Lot.checkVersion(expected: Long) {
    if (version != expected) fail(409, "VERSION_CONFLICT", "Версия покупки изменилась",
        obj("resourceId" to id, "currentVersion" to version))
}

internal fun Tx.updatePurchase(group: UUID, actor: Member, lotId: UUID, input: JsonObject): JsonObject {
    val old = lot(group, lotId)
    if (actor.userId != old.payerUser) fail(403, "FORBIDDEN", "Изменять покупку может плательщик")
    old.checkVersion(input.number("expectedVersion", 1))
    val period = currentPeriod(group, lotId) ?: fail(409, "EDIT_FORBIDDEN", "Покупка удалена")
    if (period.ownerUser != null && period.ownerUser != actor.userId) {
        fail(403, "FORBIDDEN", "Остаток принадлежит другому участнику")
    }
    val previous = lotJson(old)
    val eventId = UUID.randomUUID()
    when (input.str("changeKind")) {
        "METADATA" -> {
            val changes = input.keys - setOf("changeKind", "expectedVersion")
            if (changes.isEmpty() || !setOf("name", "barcode", "purchaseDate").containsAll(changes)) invalid("Проверьте поля исправления")
            val name = if ("name" in changes) input.str("name", 1, 160) else old.name
            if (name.isBlank()) invalid("Укажите название покупки")
            val barcode = if ("barcode" in changes) input.barcode() else old.barcode
            val date = if ("purchaseDate" in changes) input.date() else old.date
            if (name == old.name && barcode == old.barcode && date == old.date) return previous
            exec("""UPDATE purchase_lots SET product_name=?,barcode=?,purchase_date=? WHERE group_id=? AND id=?""",
                name, barcode, date, group, lotId)
        }
        "FINANCIAL" -> {
            if (input.keys.any { it in setOf("name", "barcode", "purchaseDate") }) invalid("Проверьте поля исправления")
            val terms = input.terms()
            requireEditable(group, period, false)
            val participants = query("""SELECT m.user_id FROM split_participants s JOIN memberships m
                ON (m.group_id,m.id)=(s.group_id,s.membership_id) WHERE s.group_id=? AND s.period_id=?""",
                group, period.id) { it.id("user_id") }.toSet()
            if (terms.quantity == period.baseQuantity && terms.cost == period.baseCost &&
                terms.mode == period.mode && terms.users.toSet() == participants) return previous
            if (terms.quantity > period.remaining) requireStockOwnerForIncrease(group, period)
            Ledger.voidPeriod(this, group, period.id, eventId)
            exec("UPDATE valuation_slices SET retired_by_event_id=? WHERE group_id=? AND period_id=? AND retired_by_event_id IS NULL",
                eventId, group, period.id)
            exec("DELETE FROM split_participants WHERE group_id=? AND period_id=?", group, period.id)
            exec("""UPDATE lot_periods SET mode=?,base_quantity=?,base_cost_minor=?,remaining_quantity=? WHERE group_id=? AND id=?""",
                terms.mode, terms.quantity, terms.cost, terms.quantity, group, period.id)
            exec("UPDATE purchase_lots SET initial_quantity=?,initial_cost_minor=? WHERE group_id=? AND id=?",
                terms.quantity, terms.cost, group, lotId)
            initializeValue(group, period.id, old.payer, terms.quantity, terms.cost, terms.mode, terms.users)
        }
        else -> invalid("Неизвестный вид исправления")
    }
    bumpLot(group, lotId)
    return purchaseEvent(actor, lot(group, lotId), "UPDATE_PURCHASE", previous, eventId)
}

internal fun Tx.deletePurchase(group: UUID, actor: Member, lotId: UUID, version: Long) {
    val l = lot(group, lotId)
    if (actor.userId != l.payerUser && actor.userId != l.authorUser) fail(403, "FORBIDDEN", "Нет права удалить покупку")
    l.checkVersion(version)
    val period = currentPeriod(group, lotId) ?: fail(409, "DELETE_FORBIDDEN", "Покупка уже удалена")
    requireEditable(group, period, true)
    val previous = lotJson(l)
    val eventId = UUID.randomUUID()
    Ledger.voidPeriod(this, group, period.id, eventId)
    exec("UPDATE valuation_slices SET retired_by_event_id=? WHERE group_id=? AND period_id=? AND retired_by_event_id IS NULL",
        eventId, group, period.id)
    exec("UPDATE lot_periods SET state='VOID',remaining_quantity=0,closed_at=clock_timestamp() WHERE group_id=? AND id=?", group, period.id)
    exec("UPDATE purchase_lots SET state='DELETED',version=version+1 WHERE group_id=? AND id=?", group, lotId)
    purchaseEvent(actor, lot(group, lotId), "DELETE_PURCHASE", previous, eventId)
}
