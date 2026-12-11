package nibby.finance

import kotlinx.serialization.json.JsonObject
import nibby.core.obj
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

internal fun ResultSet.uid(name: String): UUID = getObject(name, UUID::class.java)
private fun ResultSet.instant(name: String): Instant? = getTimestamp(name)?.toInstant()

internal data class DebtOperation(
    val id: UUID, val group: UUID, val kind: String, val debtor: UUID, val creditor: UUID,
    val initiator: UUID, val amount: Long, val state: String, val version: Long,
    val created: Instant, val resolved: Instant?
) {
    fun json() = obj("id" to id, "groupId" to group, "kind" to kind, "debtorUserId" to debtor,
        "creditorUserId" to creditor, "initiatorUserId" to initiator, "amountMinor" to amount,
        "state" to state, "version" to version, "createdAt" to created, "resolvedAt" to resolved)
}

internal fun operationRow(row: ResultSet) = DebtOperation(
    row.uid("id"), row.uid("group_id"), row.getString("kind"), row.uid("debtor_user_id"),
    row.uid("creditor_user_id"), row.uid("initiator_user_id"), row.getLong("amount_minor"),
    row.getString("state"), row.getLong("version"), row.instant("created_at")!!, row.instant("resolved_at"))

internal fun chargeJson(row: ResultSet): JsonObject = obj(
    "id" to row.uid("id"), "periodId" to row.uid("period_id"),
    "consumptionId" to row.getObject("stock_operation_id"), "amountMinor" to row.getLong("amount_minor"),
    "debtorUserId" to row.uid("debtor_user_id"), "creditorUserId" to row.uid("creditor_user_id"),
    "settledMinor" to row.getLong("settled_minor"), "offsetMinor" to row.getLong("offset_minor"),
    "outstandingMinor" to row.getLong("outstanding_minor"), "sequence" to row.getLong("sequence"),
    "voided" to (row.getObject("voided_by_event_id") != null), "createdAt" to row.instant("created_at"))

internal fun allocationJson(row: ResultSet): JsonObject = obj(
    "id" to row.uid("allocation_id"), "chargeId" to row.uid("charge_id"),
    "debtOperationId" to row.uid("debt_operation_id"), "amountMinor" to row.getLong("allocation_amount"),
    "position" to row.getInt("position"))

internal fun sourceJson(row: ResultSet): JsonObject = obj(
    "lotId" to row.uid("lot_id"), "name" to row.getString("product_name"),
    "purchaseDate" to row.getString("purchase_date"), "mode" to if (row.getObject("stock_operation_id") == null) "EQUAL" else "BY_CONSUMPTION")

internal fun offsetJson(row: ResultSet): JsonObject = obj(
    "id" to row.uid("offset_id"), "firstChargeId" to row.uid("first_charge_id"),
    "secondChargeId" to row.uid("second_charge_id"), "amountMinor" to row.getLong("offset_amount"),
    "sequence" to row.getLong("offset_sequence"), "reversedByEventId" to row.getObject("reversed_by_event_id"))

internal fun balanceJson(row: ResultSet): JsonObject = Balance(
    row.uid("first_user_id"), row.uid("second_user_id"), row.getBigDecimal("net_minor").toBigIntegerExact()).json()
