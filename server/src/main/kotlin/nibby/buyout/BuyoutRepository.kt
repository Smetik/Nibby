package nibby.buyout

import kotlinx.serialization.json.JsonObject
import nibby.core.Paging
import nibby.core.Tx
import nibby.core.notFound
import nibby.core.obj
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

internal data class SourcePeriod(val id: UUID, val owner: UUID?, val remaining: Long, val state: String)

internal data class Buyout(
    val id: UUID, val group: UUID, val source: UUID, val seller: UUID, val buyer: UUID, val buyerMember: UUID,
    val quantity: Long, val price: Long, val mode: String, val participants: List<UUID>, val state: String,
    val version: Long, val transfer: UUID?, val createdAt: Instant, val updatedAt: Instant,
    val productName: String, val productUnit: String
) {
    fun json() = obj("id" to id, "groupId" to group, "sourcePeriodId" to source, "sellerUserId" to seller,
        "buyerUserId" to buyer, "agreedQuantity" to quantity, "priceMinor" to price, "newMode" to mode,
        "participantUserIds" to participants, "state" to state, "version" to version, "transferId" to transfer,
        "createdAt" to createdAt, "updatedAt" to updatedAt, "productName" to productName, "productUnit" to productUnit)
}

internal class BuyoutRepository(private val tx: Tx) {
    fun current(group: UUID, lot: UUID): SourcePeriod = tx.query(
        """SELECT p.id,m.user_id,p.remaining_quantity,p.state FROM lot_periods p
           JOIN purchase_lots l ON l.group_id=p.group_id AND l.id=p.lot_id
           LEFT JOIN memberships m ON m.group_id=p.group_id AND m.id=p.owner_membership_id
           WHERE p.group_id=? AND p.lot_id=? AND l.state='ACTIVE' AND p.state='ACTIVE'""", group, lot
    ) { source(it) }.singleOrNull() ?: notFound()

    fun source(group: UUID, id: UUID): SourcePeriod = tx.query(
        """SELECT p.id,m.user_id,p.remaining_quantity,p.state FROM lot_periods p LEFT JOIN memberships m
           ON m.group_id=p.group_id AND m.id=p.owner_membership_id WHERE p.group_id=? AND p.id=?""", group, id
    ) { source(it) }.singleOrNull() ?: notFound()

    fun hasOpenDeal(group: UUID, source: UUID, quantity: Long, buyer: UUID? = null): Boolean = tx.query("""
        SELECT EXISTS(SELECT 1 FROM buyout_requests WHERE group_id=? AND source_period_id=? AND agreed_quantity=?
            AND (state IN ('ACCEPTED','PAYMENT_MARKED','PAYMENT_REJECTED') OR (state='PROPOSED' AND buyer_membership_id=?)))
        """, group, source, quantity, buyer) { it.getBoolean(1) }.single()

    fun insert(group: UUID, buyer: UUID, proposal: Proposal): UUID {
        val id = tx.query("""INSERT INTO buyout_requests
            (group_id,source_period_id,buyer_membership_id,agreed_quantity,price_minor,new_mode)
            VALUES (?,?,?,?,?,?) RETURNING id""", group, proposal.source, buyer, proposal.quantity, proposal.price, proposal.mode
        ) { it.getObject(1, UUID::class.java) }.single()
        if (proposal.participants.isNotEmpty()) {
            val inserted = tx.exec("""INSERT INTO buyout_split_participants(group_id,request_id,membership_id)
                SELECT group_id,?,id FROM memberships WHERE group_id=? AND state='ACTIVE' AND user_id=ANY(?::uuid[])""",
                id, group, proposal.participants.joinToString(",", "{", "}"))
            if (inserted != proposal.participants.size) nibby.core.invalid("participantUserIds")
        }
        return id
    }

    fun participantsActive(group: UUID, id: UUID): Boolean = tx.query("""
        SELECT NOT EXISTS (SELECT 1 FROM buyout_split_participants s JOIN memberships m
        ON m.group_id=s.group_id AND m.id=s.membership_id WHERE s.group_id=? AND s.request_id=? AND m.state<>'ACTIVE')
        """, group, id) { it.getBoolean(1) }.single()

    fun transition(group: UUID, id: UUID, state: String) {
        tx.exec("UPDATE buyout_requests SET state=?,version=version+1,updated_at=clock_timestamp() WHERE group_id=? AND id=?",
            state, group, id)
    }

    fun get(group: UUID, id: UUID): Buyout = tx.query("$SELECT_BUYOUT WHERE b.group_id=? AND b.id=?", group, id,
        map = ::buyout).singleOrNull() ?: notFound()

    fun list(group: UUID, page: Paging): JsonObject = page.page(tx.query(
        "$SELECT_BUYOUT WHERE b.group_id=? ORDER BY b.created_at,b.id LIMIT ? OFFSET ?", group, page.limit + 1, page.offset
    ) { buyout(it).json() })

    private fun source(row: ResultSet) = SourcePeriod(row.getObject("id", UUID::class.java),
        row.getObject("user_id", UUID::class.java), row.getLong("remaining_quantity"), row.getString("state"))

    private fun buyout(row: ResultSet) = Buyout(
        row.getObject("id", UUID::class.java), row.getObject("group_id", UUID::class.java),
        row.getObject("source_period_id", UUID::class.java), row.getObject("seller", UUID::class.java),
        row.getObject("buyer", UUID::class.java), row.getObject("buyer_membership_id", UUID::class.java),
        row.getLong("agreed_quantity"), row.getLong("price_minor"), row.getString("new_mode"),
        (row.getArray("participants").array as Array<*>).map { it as UUID },
        row.getString("state"), row.getLong("version"), row.getObject("transfer_id", UUID::class.java),
        row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant(),
        row.getString("product_name"), row.getString("product_unit")
    )

    private companion object {
        const val SELECT_BUYOUT = """SELECT b.*,seller.user_id seller,buyer.user_id buyer,o.id transfer_id,l.product_name,l.unit product_unit,
            ARRAY(SELECT m.user_id FROM buyout_split_participants s JOIN memberships m
              ON m.group_id=s.group_id AND m.id=s.membership_id WHERE s.group_id=b.group_id AND s.request_id=b.id
              ORDER BY m.queue_order) participants
            FROM buyout_requests b JOIN lot_periods p ON p.group_id=b.group_id AND p.id=b.source_period_id
            JOIN purchase_lots l ON l.group_id=p.group_id AND l.id=p.lot_id
            JOIN memberships seller ON seller.group_id=p.group_id AND seller.id=p.owner_membership_id
            JOIN memberships buyer ON buyer.group_id=b.group_id AND buyer.id=b.buyer_membership_id
            LEFT JOIN stock_operations o ON o.group_id=b.group_id AND o.buyout_request_id=b.id"""
    }
}

fun Tx.buyoutJson(group: UUID, id: UUID): JsonObject = BuyoutRepository(this).get(group, id).json()
