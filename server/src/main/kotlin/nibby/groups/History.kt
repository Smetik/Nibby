package nibby.groups

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonPrimitive
import nibby.core.Paging
import nibby.core.Tx
import nibby.core.fail
import nibby.core.obj
import java.time.OffsetDateTime
import java.util.UUID

internal data class HistoryFilter(
    val lotId: UUID?, val kind: String?, val actorUserId: UUID?, val from: OffsetDateTime?, val to: OffsetDateTime?
) {
    init {
        if (kind != null && (kind.codePointCount(0, kind.length) > 40 || '\u0000' in kind))
            fail(422, "VALIDATION_ERROR", "Недопустимый вид события")
        if (from != null && to != null && from.isAfter(to))
            fail(422, "VALIDATION_ERROR", "Начало периода позже его окончания")
    }
}

internal fun Tx.history(group: UUID, page: Paging, filter: HistoryFilter): JsonObject {
    val criteria = mutableListOf("e.group_id=?")
    val args = mutableListOf<Any?>(group)
    fun where(condition: String, vararg values: Any?) {
        criteria += condition
        args.addAll(values)
    }
    filter.lotId?.let {
        where("""(e.payload #>> '{details,lotId}'=? OR e.payload #>> '{details,purchase,id}'=?
                     OR EXISTS (SELECT 1 FROM lot_periods p WHERE p.group_id=e.group_id AND p.lot_id=?
                                AND p.id::text=e.payload #>> '{details,buyout,sourcePeriodId}'))""",
            it.toString(), it.toString(), it)
    }
    filter.kind?.let { where("e.kind=?", it) }
    filter.actorUserId?.let { where("m.user_id=?", it) }
    filter.from?.let { where("e.created_at>=?", it) }
    filter.to?.let { where("e.created_at<?", it) }
    args += page.limit + 1
    args += page.offset
    val items = query(
        """SELECT e.*,m.user_id,c.id AS cancellation_id,l.unit AS stock_unit FROM history_events e
           JOIN memberships m ON m.group_id=e.group_id AND m.id=e.actor_membership_id
           LEFT JOIN stock_operations c ON c.group_id=e.group_id AND c.cancel_of_id=e.resource_id
             AND e.resource_type='STOCK_OPERATION' AND e.kind='RECORD_CONSUMPTION'
           LEFT JOIN stock_operations o ON o.group_id=e.group_id AND o.id=e.resource_id AND e.resource_type='STOCK_OPERATION'
           LEFT JOIN lot_periods p ON p.group_id=o.group_id AND p.id=o.period_id
           LEFT JOIN purchase_lots l ON l.group_id=p.group_id AND l.id=p.lot_id
           WHERE ${criteria.joinToString(" AND ")} ORDER BY e.sequence DESC LIMIT ? OFFSET ?""", *args.toTypedArray()
    ) {
        val payload = Json.parseToJsonElement(it.getString("payload")).jsonObject - "commandResult"
        val details = payload.getValue("details").jsonObject
        val unit = it.getString("stock_unit")
        val cancellation = it.getString("cancellation_id")
        var enriched = if (unit == null) details else details + ("unit" to JsonPrimitive(unit))
        if (cancellation != null) {
            val operation = details.getValue("operation").jsonObject
            enriched = enriched + ("operation" to JsonObject(operation + ("cancellationId" to JsonPrimitive(cancellation))))
        }
        val response = payload + ("details" to JsonObject(enriched))
        JsonObject(response + obj(
            "id" to it.getString("id"), "actorUserId" to it.getString("user_id"), "kind" to it.getString("kind"),
            "sequence" to it.getLong("sequence"), "resourceType" to it.getString("resource_type"),
            "resourceId" to it.getString("resource_id"),
            "createdAt" to it.getObject("created_at", OffsetDateTime::class.java).toInstant()
        ))
    }
    return page.page(items)
}
