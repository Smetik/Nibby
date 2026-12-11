package nibby.finance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import nibby.core.*
import org.jetbrains.exposed.sql.insert
import java.time.Instant
import java.util.UUID

internal object DebtOperations {
    fun create(tx: Tx, group: UUID, actor: Member, kind: String, debtor: UUID, creditor: UUID, amount: Long): Reply {
        val state = FinancialRules.initialState(kind, actor.userId, debtor, creditor)
        val debtorMember = activeMembership(tx, group, debtor)
        val creditorMember = activeMembership(tx, group, creditor)
        val available = owed(tx, group, debtor, creditor)
        if (amount > available) fail(409, "DEBT_CHANGED", "Текущий долг меньше указанной суммы.",
            obj("resourceId" to debtor, "currentDebtMinor" to available))

        val id = UUID.randomUUID()
        tx.exec("""INSERT INTO debt_operations(id,group_id,kind,debtor_membership_id,creditor_membership_id,
            initiator_membership_id,amount_minor,state,resolved_at) VALUES (?,?,?,?,?,?,?,?,
            CASE WHEN ?='CONFIRMED' THEN now() END)""", id, group, kind, debtorMember, creditorMember,
            actor.id, amount, state, state)
        val op = get(tx, group, id)
        if (state == "CONFIRMED") allocate(tx, op)
        val response = result(tx, op)
        record(tx, actor.id, op, null, null, response.takeIf { state == "CONFIRMED" })
        return Reply(201, response, "/api/v1/groups/$group/debt-operations/${op.id}")
    }

    fun requireCreditor(tx: Tx, group: UUID, id: UUID, actor: Member): DebtOperation {
        val op = get(tx, group, id)
        if (op.creditor != actor.userId) fail(403, "FORBIDDEN", "Решение может принять только кредитор.")
        return op
    }

    fun decide(tx: Tx, group: UUID, id: UUID, actor: Member, confirm: Boolean, expected: Long, reason: String?): Reply {
        val op = requireCreditor(tx, group, id, actor)
        if (confirm && op.state == "CONFIRMED") return Reply(200, confirmedResult(tx, op))
        if (op.version != expected) fail(409, "VERSION_CONFLICT", "Версия операции изменилась.", current(op))
        if (op.state != "PENDING") fail(409, "INVALID_STATE", "Операция уже завершена.", current(op))
        val available = owed(tx, group, op.debtor, op.creditor)
        val state = FinancialRules.decision(op.kind, confirm, op.amount, available)
        val updated = resolve(tx, group, actor.id, op, state, reason)
        if (confirm && state != "CONFIRMED") return errorReply(409, "DEBT_CHANGED",
            "Текущий долг меньше суммы запроса.", obj("resourceId" to op.id, "state" to state,
                "currentVersion" to updated.version, "currentDebtMinor" to available))
        return Reply(200, if (state == "CONFIRMED") confirmedResult(tx, updated) else result(tx, updated))
    }

    fun resolve(tx: Tx, group: UUID, actor: UUID, op: DebtOperation, state: String, reason: String?): DebtOperation {
        check(tx.exec("""UPDATE debt_operations SET state=?,resolved_at=clock_timestamp(),version=version+1
            WHERE group_id=? AND id=? AND state='PENDING'""", state, group, op.id) == 1)
        val updated = get(tx, group, op.id)
        val response = if (state == "CONFIRMED") {
            allocate(tx, updated)
            result(tx, updated)
        } else null
        record(tx, actor, updated, op.version, reason, response)
        return updated
    }

    fun get(tx: Tx, group: UUID, id: UUID): DebtOperation =
        tx.query("SELECT * FROM operation_parties WHERE group_id=? AND id=?", group, id, map = ::operationRow)
            .singleOrNull() ?: fail(404, "NOT_FOUND", "Долговая операция не найдена.")

    fun result(tx: Tx, op: DebtOperation): JsonObject {
        val parts = tx.query("""SELECT id AS allocation_id,charge_id,debt_operation_id,
            amount_minor AS allocation_amount,position FROM settlement_allocations
            WHERE group_id=? AND debt_operation_id=? ORDER BY position""", op.group, op.id, map = ::allocationJson)
        return obj("operation" to op.json(), "allocations" to parts,
            "balance" to Ledger.balance(tx, op.group, op.debtor, op.creditor).json(), "asOf" to Instant.now())
    }

    private fun confirmedResult(tx: Tx, op: DebtOperation): JsonObject {
        val history = tx.query("""SELECT payload->'commandResult' FROM history_events
            WHERE group_id=? AND resource_type='DEBT_OPERATION' AND resource_id=? AND payload->'commandResult' IS NOT NULL
            ORDER BY sequence DESC LIMIT 1""",
            op.group, op.id) { Json.parseToJsonElement(it.getString(1)).jsonObject }.singleOrNull()
        if (history != null) return history
        // для старых подтверждений берём снимок из квитанции
        return tx.query("""SELECT response_body->'body' FROM idempotency_records
            WHERE group_id=? AND operation IN ('decideDebtOperation','createDebtOperation')
              AND response_body #>> '{body,operation,id}'=?
              AND response_body #>> '{body,operation,state}'='CONFIRMED'
            ORDER BY created_at,id LIMIT 1""", op.group, op.id.toString()) {
            Json.parseToJsonElement(it.getString(1)).jsonObject
        }.singleOrNull() ?: result(tx, op)
    }

    private fun record(tx: Tx, actor: UUID, op: DebtOperation, previous: Long?, reason: String?, response: JsonObject?) {
        tx.event(op.group, actor, if (previous == null) "CREATE_DEBT_OPERATION" else "RESOLVE_DEBT_OPERATION",
            "DEBT_OPERATION", op.id, obj("type" to "DEBT", "operation" to op.json()),
            amountMinor = op.amount, beforeVersion = previous, afterVersion = op.version, reason = reason, commandResult = response)
    }

    private fun allocate(tx: Tx, op: DebtOperation) {
        val charges = Ledger.outstanding(tx, op.group, op.debtor, op.creditor)
        FinancialRules.settle(op.amount, charges).forEachIndexed { index, part ->
            Settlements.insert {
                it[id] = UUID.randomUUID()
                it[group] = op.group
                it[charge] = part.id
                it[operation] = op.id
                it[amount] = part.amount
                it[position] = index
            }
        }
    }

    private fun current(op: DebtOperation) = obj("resourceId" to op.id, "state" to op.state, "currentVersion" to op.version)

    private fun activeMembership(tx: Tx, group: UUID, user: UUID): UUID = tx.query(
        "SELECT id FROM memberships WHERE group_id=? AND user_id=? AND state='ACTIVE'", group, user) { it.uid("id") }
        .singleOrNull() ?: fail(404, "NOT_FOUND", "Участник группы не найден.")

    private fun owed(tx: Tx, group: UUID, debtor: UUID, creditor: UUID): Long {
        val balance = Ledger.balance(tx, group, debtor, creditor)
        return if (balance.debtor == debtor) balance.amount else 0
    }
}
