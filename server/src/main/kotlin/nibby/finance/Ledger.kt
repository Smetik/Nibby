package nibby.finance

import kotlinx.serialization.json.JsonObject
import nibby.core.*
import org.jetbrains.exposed.sql.insert
import java.math.BigInteger
import java.util.UUID

data class Voided(val chargeIds: List<UUID>, val offsetIds: List<UUID>)

internal data class Balance(val first: UUID, val second: UUID, val signed: BigInteger) {
    val amount: Long = FinancialRules.minor(signed.abs())
    val debtor: UUID? = when (signed.signum()) { 1 -> first; -1 -> second; else -> null }
    private val creditor: UUID? = when (signed.signum()) { 1 -> second; -1 -> first; else -> null }

    fun json() = obj("firstUserId" to first, "secondUserId" to second, "debtorUserId" to debtor,
        "creditorUserId" to creditor, "amountMinor" to amount)
}

object Ledger {
    fun addCharge(tx: Tx, groupId: UUID, periodId: UUID, consumptionId: UUID?, debtorMembershipId: UUID,
                  creditorMembershipId: UUID, amountMinor: Long): JsonObject? {
        require(amountMinor >= 0)
        if (amountMinor == 0L || debtorMembershipId == creditorMembershipId) return null
        val debtor = tx.userOf(groupId, debtorMembershipId)
        val creditor = tx.userOf(groupId, creditorMembershipId)
        if (debtor == creditor) return null
        val id = UUID.randomUUID()
        tx.exec("""
            INSERT INTO charges(id, group_id, period_id, stock_operation_id, debtor_membership_id,
                                creditor_membership_id, amount_minor, sequence)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """, id, groupId, periodId, consumptionId, debtorMembershipId, creditorMembershipId,
            amountMinor, tx.nextSequence(groupId))
        reconcile(tx, groupId, debtor, creditor)
        return tx.query("SELECT * FROM charge_balances WHERE group_id=? AND id=?", groupId, id, map = ::chargeJson).single()
    }

    fun hasSettlements(tx: Tx, groupId: UUID, periodId: UUID): Boolean =
        tx.query("""SELECT 1 FROM charges c JOIN settlement_allocations s
            ON (s.group_id, s.charge_id)=(c.group_id,c.id)
            WHERE c.group_id=? AND c.period_id=? LIMIT 1""", groupId, periodId) { true }.isNotEmpty()

    fun voidConsumption(tx: Tx, groupId: UUID, consumptionId: UUID, eventId: UUID): Voided =
        void(tx, groupId, "stock_operation_id", consumptionId, eventId, "CANCELLATION_FORBIDDEN")

    fun voidPeriod(tx: Tx, groupId: UUID, periodId: UUID, eventId: UUID): Voided =
        void(tx, groupId, "period_id", periodId, eventId, "EDIT_FORBIDDEN")

    private fun void(tx: Tx, group: UUID, column: String, source: UUID, event: UUID, blockedCode: String): Voided {
        val charges = tx.query("""SELECT id,debtor_user_id,creditor_user_id,settled_minor,amount_minor
            FROM charge_balances WHERE group_id=? AND $column=? AND voided_by_event_id IS NULL ORDER BY sequence""",
            group, source) {
            if (it.getLong("settled_minor") > 0)
                fail(409, blockedCode, "С начислением уже связан подтверждённый возврат или прощение.")
            val debtor = it.uid("debtor_user_id")
            val creditor = it.uid("creditor_user_id")
            val pair = orderedPair(debtor, creditor)
            val amount = it.getLong("amount_minor").toBigInteger()
            ChargeToVoid(it.uid("id"), pair, if (debtor == pair.first) amount else -amount)
        }
        val byPair = charges.groupBy { it.pair }
        for ((pair, affected) in byPair) {
            if (tx.hasFormerParty(group, pair)) {
                val before = signedBalance(tx, group, pair)
                // зачёт одинаково уменьшает обе стороны долга
                val after = before - affected.fold(BigInteger.ZERO) { sum, charge -> sum + charge.signed }
                if (after.signum() != 0 && (after.signum() != before.signum() || after.abs() > before.abs())) {
                    fail(409, "FORMER_MEMBER_RESTORATION", "Корректировка восстановит задолженность выбывшего участника.")
                }
            }
        }
        val offsets = mutableListOf<UUID>()
        for (charge in charges) {
            val id = charge.id
            offsets += tx.query("""UPDATE offset_allocations SET reversed_by_event_id=?
                WHERE group_id=? AND reversed_by_event_id IS NULL AND ? IN (first_charge_id,second_charge_id)
                RETURNING id""", event, group, id) { it.uid("id") }
            tx.exec("UPDATE charges SET voided_by_event_id=? WHERE group_id=? AND id=?", event, group, id)
        }
        for ((first, second) in byPair.keys) reconcile(tx, group, first, second)
        return Voided(charges.map { it.id }, offsets)
    }

    private fun reconcile(tx: Tx, group: UUID, debtor: UUID, creditor: UUID) {
        val left = outstanding(tx, group, debtor, creditor)
        val right = outstanding(tx, group, creditor, debtor)
        for (part in FinancialRules.offsets(left, right)) {
            // сравниваем UUID в порядке байтов PostgreSQL
            val leftFirst = part.first.toString() < part.second.toString()
            val next = tx.nextSequence(group)
            Offsets.insert {
                it[id] = UUID.randomUUID()
                it[Offsets.group] = group
                it[first] = if (leftFirst) part.first else part.second
                it[second] = if (leftFirst) part.second else part.first
                it[amount] = part.amount
                it[sequence] = next
            }
        }
        // переполнение баланса пары откатывает всю команду
        balance(tx, group, debtor, creditor)
    }

    internal fun outstanding(tx: Tx, group: UUID, debtor: UUID, creditor: UUID): List<Due> =
        tx.query("""SELECT id,outstanding_minor FROM charge_balances WHERE group_id=? AND debtor_user_id=?
            AND creditor_user_id=? AND outstanding_minor>0 ORDER BY sequence""", group, debtor, creditor) {
            Due(it.uid("id"), it.getLong("outstanding_minor"))
        }

    internal fun balance(tx: Tx, group: UUID, user: UUID, other: UUID): Balance {
        val pair = orderedPair(user, other)
        return Balance(pair.first, pair.second, signedBalance(tx, group, pair))
    }

    private fun signedBalance(tx: Tx, group: UUID, pair: Pair<UUID, UUID>): BigInteger =
        tx.query("""SELECT net_minor FROM pair_balances WHERE group_id=? AND first_user_id=? AND second_user_id=?""",
            group, pair.first, pair.second) { it.getBigDecimal(1).toBigIntegerExact() }.singleOrNull() ?: BigInteger.ZERO

    private fun orderedPair(user: UUID, other: UUID) =
        if (user.toString() <= other.toString()) user to other else other to user

    private fun Tx.hasFormerParty(group: UUID, pair: Pair<UUID, UUID>): Boolean =
        query("""SELECT count(*) FROM memberships WHERE group_id=? AND state='ACTIVE' AND user_id IN (?,?)""",
            group, pair.first, pair.second) { it.getInt(1) }.single() < 2

    private data class ChargeToVoid(val id: UUID, val pair: Pair<UUID, UUID>, val signed: BigInteger)

    fun debtsFor(tx: Tx, groupId: UUID, userId: UUID?): List<JsonObject> = tx.query("""
        SELECT * FROM pair_balances WHERE group_id=? AND net_minor<>0
        AND (?::uuid IS NULL OR ? IN (first_user_id,second_user_id)) ORDER BY first_user_id,second_user_id
        """, groupId, userId, userId, map = ::balanceJson)

    fun pendingCount(tx: Tx, groupId: UUID, userId: UUID): Long = tx.query("""
        SELECT count(*) FROM operation_parties WHERE group_id=? AND state='PENDING'
        AND ? IN (debtor_user_id,creditor_user_id)""", groupId, userId) { it.getLong(1) }.single()

    fun cancelPending(tx: Tx, groupId: UUID, userId: UUID, actorMembershipId: UUID) {
        val open = tx.query("""SELECT * FROM operation_parties WHERE group_id=? AND state='PENDING'
            AND ? IN (debtor_user_id,creditor_user_id) ORDER BY created_at,id""", groupId, userId, map = ::operationRow)
        open.forEach { DebtOperations.resolve(tx, groupId, actorMembershipId, it, "CANCELLED", null) }
    }
}

private fun Tx.userOf(group: UUID, member: UUID): UUID = query(
    "SELECT user_id FROM memberships WHERE group_id=? AND id=?", group, member) { it.uid("user_id") }.single()
