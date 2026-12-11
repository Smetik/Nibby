package nibby.finance

import kotlinx.serialization.json.JsonObject
import nibby.core.*
import java.util.UUID

internal class DebtRead(private val tx: Tx, private val group: UUID) {
    fun balances(page: Paging) = page.page(tx.query("""SELECT * FROM pair_balances WHERE group_id=? AND net_minor<>0
        ORDER BY first_user_id,second_user_id LIMIT ? OFFSET ?""", group, page.limit + 1, page.offset, map = ::balanceJson))

    fun operations(actor: UUID, other: UUID?, kind: String?, state: String?, page: Paging): JsonObject {
        if (other != null) requireOther(actor, other)
        val rows = tx.query("""SELECT * FROM operation_parties WHERE group_id=?
            AND (?::uuid IS NULL OR ((debtor_user_id=? AND creditor_user_id=?) OR (debtor_user_id=? AND creditor_user_id=?)))
            AND (?::text IS NULL OR kind=?) AND (?::text IS NULL OR state=?)
            ORDER BY created_at,id LIMIT ? OFFSET ?""", group, other, actor, other, other, actor,
            kind, kind, state, state, page.limit + 1, page.offset) { operationRow(it).json() }
        return page.page(rows)
    }

    fun details(actor: UUID, other: UUID, page: Paging): JsonObject {
        requireOther(actor, other)
        val charges = tx.query("""SELECT c.*, p.lot_id,l.product_name,l.purchase_date
            FROM charge_balances c
            JOIN lot_periods p ON (p.group_id,p.id)=(c.group_id,c.period_id)
            JOIN purchase_lots l ON (l.group_id,l.id)=(p.group_id,p.lot_id)
            WHERE c.group_id=? AND ((c.debtor_user_id=? AND c.creditor_user_id=?) OR (c.debtor_user_id=? AND c.creditor_user_id=?))
            ORDER BY c.sequence LIMIT ? OFFSET ?""", group, actor, other, other, actor, page.limit + 1, page.offset) {
            Triple(it.uid("id"), chargeJson(it), sourceJson(it))
        }
        val ids = charges.take(page.limit).map { it.first }
        val settlements = if (ids.isEmpty()) emptyMap() else settlements(ids)
        val offsets = if (ids.isEmpty()) emptyMap() else offsets(ids)
        val items = charges.map { (id, charge, source) ->
            obj("charge" to charge, "source" to source, "settlements" to settlements[id].orEmpty(),
                "offsets" to offsets[id].orEmpty())
        }
        return JsonObject(page.page(items) + ("balance" to Ledger.balance(tx, group, actor, other).json()))
    }

    private fun settlements(ids: List<UUID>): Map<UUID, List<JsonObject>> {
        val placeholders = ids.joinToString { "?" }
        val data = tx.query("""SELECT op.*, s.id AS allocation_id, s.charge_id,s.debt_operation_id,s.amount_minor AS allocation_amount,s.position
            FROM settlement_allocations s JOIN operation_parties op ON (op.group_id,op.id)=(s.group_id,s.debt_operation_id)
            WHERE s.group_id=? AND s.charge_id IN ($placeholders) ORDER BY op.resolved_at,op.id,s.position""",
            group, *ids.toTypedArray()) {
            it.uid("charge_id") to obj("allocation" to allocationJson(it), "operation" to operationRow(it).json())
        }
        return data.groupBy({ it.first }, { it.second })
    }

    private fun offsets(ids: List<UUID>): Map<UUID, List<JsonObject>> {
        val placeholders = ids.joinToString { "?" }
        val data = tx.query("""SELECT source_charge.id AS origin_id,c.*,p.lot_id,l.product_name,l.purchase_date,
                   o.id AS offset_id,o.amount_minor AS offset_amount,o.sequence AS offset_sequence,
                   o.reversed_by_event_id,o.first_charge_id,o.second_charge_id
            FROM charges source_charge
            JOIN offset_allocations o ON o.group_id=source_charge.group_id AND source_charge.id IN (o.first_charge_id,o.second_charge_id)
            JOIN charge_balances c ON c.group_id=o.group_id AND c.id=CASE WHEN source_charge.id=o.first_charge_id
                  THEN o.second_charge_id ELSE o.first_charge_id END
            JOIN lot_periods p ON (p.group_id,p.id)=(c.group_id,c.period_id)
            JOIN purchase_lots l ON (l.group_id,l.id)=(p.group_id,p.lot_id)
            WHERE source_charge.group_id=? AND source_charge.id IN ($placeholders) ORDER BY o.sequence""",
            group, *ids.toTypedArray()) {
            it.uid("origin_id") to obj("offset" to offsetJson(it), "counterCharge" to chargeJson(it),
                "counterSource" to sourceJson(it))
        }
        return data.groupBy({ it.first }, { it.second })
    }

    private fun requireOther(actor: UUID, other: UUID) {
        if (actor == other) fail(422, "VALIDATION_ERROR", "Выберите другого участника.")
        if (tx.query("SELECT 1 FROM memberships WHERE group_id=? AND user_id=? LIMIT 1", group, other) { true }.isEmpty())
            fail(404, "NOT_FOUND", "Участник группы не найден.")
    }
}
