package nibby.groups

import kotlinx.serialization.json.JsonObject
import nibby.core.Paging
import nibby.core.Tx
import nibby.core.fail
import nibby.core.obj
import java.sql.ResultSet
import java.time.OffsetDateTime
import java.util.UUID

internal class GroupRepository(private val tx: Tx) {
    fun list(user: UUID, page: Paging): JsonObject = page.page(tx.query(
        """SELECT h.id,h.name,h.currency_code,h.created_at,m.role
           FROM memberships m JOIN households h ON h.id=m.group_id
           WHERE m.user_id=? AND m.state='ACTIVE'
           ORDER BY h.created_at,h.id LIMIT ? OFFSET ?""", user, page.limit + 1, page.offset
    ) { groupJson(it) })

    fun group(group: UUID, member: UUID, details: Boolean = false): JsonObject = tx.query(
        """SELECT h.id,h.name,h.currency_code,h.created_at,m.role,
                  CASE WHEN m.role='ADMIN' THEN h.invitation_code END AS invitation_code
           FROM households h JOIN memberships m ON m.group_id=h.id
           WHERE h.id=? AND m.id=? AND m.state='ACTIVE'""", group, member
    ) {
        val fields = groupJson(it)
        if (details) JsonObject(fields + obj("invitationCode" to it.getString("invitation_code"))) else fields
    }.singleOrNull() ?: fail(404, "NOT_FOUND", "Группа недоступна")

    fun create(name: String, code: String): UUID = tx.query(
        "INSERT INTO households (name,invitation_code) VALUES (?,?) RETURNING id", name, code
    ) { it.getObject("id", UUID::class.java) }.single()

    fun lockByInvitation(code: String): UUID = tx.query(
        "SELECT id FROM households WHERE invitation_code=? FOR UPDATE", code
    ) { it.getObject("id", UUID::class.java) }.singleOrNull()
        ?: fail(404, "INVALID_INVITATION", "Код приглашения недействителен")

    fun addMember(group: UUID, user: UUID, role: String): UUID = tx.query(
        "INSERT INTO memberships (group_id,user_id,role,queue_order) VALUES (?,?,?,?) RETURNING id",
        group, user, role, tx.nextSequence(group)
    ) { it.getObject("id", UUID::class.java) }.single()

    fun activeMemberId(group: UUID, user: UUID): UUID? = tx.query(
        "SELECT id FROM memberships WHERE group_id=? AND user_id=? AND state='ACTIVE'", group, user
    ) { it.getObject("id", UUID::class.java) }.singleOrNull()

    fun member(group: UUID, id: UUID): JsonObject = tx.query(
        "$MEMBER_SELECT WHERE m.group_id=? AND m.id=?", group, id
    ) { membershipJson(it) }.single()

    fun members(group: UUID, state: String, page: Paging): JsonObject = page.page(tx.query(
        "$MEMBER_SELECT WHERE m.group_id=? AND m.state=? ORDER BY m.joined_at,m.id LIMIT ? OFFSET ?",
        group, state, page.limit + 1, page.offset
    ) { membershipJson(it) })

    fun transfer(group: UUID, previous: UUID, next: UUID) {
        tx.exec("UPDATE memberships SET role='MEMBER' WHERE group_id=? AND id=?", group, previous)
        tx.exec("UPDATE memberships SET role='ADMIN' WHERE group_id=? AND id=?", group, next)
    }

    fun end(group: UUID, member: UUID, state: String) {
        tx.exec("UPDATE memberships SET state=?, ended_at=clock_timestamp() WHERE group_id=? AND id=? AND state='ACTIVE'",
            state, group, member)
    }

    fun remainders(group: UUID, member: UUID? = null): List<JsonObject> {
        val filter = if (member == null) "" else " AND p.owner_membership_id=?"
        val args = listOfNotNull(group, member).toTypedArray()
        return tx.query(
            """SELECT p.id,p.lot_id,p.remaining_quantity,m.user_id FROM lot_periods p
               LEFT JOIN memberships m ON m.group_id=p.group_id AND m.id=p.owner_membership_id
               WHERE p.group_id=? AND p.state='ACTIVE' AND p.remaining_quantity>0 $filter
               ORDER BY p.lot_id,p.id""", *args
        ) {
            val owner = it.getString("user_id")
            obj("lotId" to it.getString("lot_id"), "periodId" to it.getString("id"), "ownerUserId" to owner,
                "remainingQuantity" to it.getLong("remaining_quantity"), "ownerKind" to if (owner == null) "GROUP" else "USER")
        }
    }

    fun pendingBuyouts(group: UUID, member: UUID): List<Pair<UUID, Long>> = tx.query(
        """SELECT b.id,b.version FROM buyout_requests b JOIN lot_periods p
           ON p.group_id=b.group_id AND p.id=b.source_period_id
           WHERE b.group_id=? AND b.state IN ('PROPOSED','ACCEPTED','PAYMENT_MARKED','PAYMENT_REJECTED')
             AND (b.buyer_membership_id=? OR p.owner_membership_id=? OR EXISTS (
                  SELECT 1 FROM buyout_split_participants s WHERE s.group_id=b.group_id
                     AND s.request_id=b.id AND s.membership_id=?))
           ORDER BY b.created_at,b.id""", group, member, member, member
    ) { it.getObject("id", UUID::class.java) to it.getLong("version") }

    private fun groupJson(row: ResultSet): JsonObject = obj(
        "id" to row.getString("id"), "name" to row.getString("name"), "currencyCode" to row.getString("currency_code"),
        "myRole" to row.getString("role"), "createdAt" to row.getObject("created_at", OffsetDateTime::class.java).toInstant()
    )

    private fun membershipJson(row: ResultSet): JsonObject = obj(
        "id" to row.getString("id"), "groupId" to row.getString("group_id"), "userId" to row.getString("user_id"),
        "displayName" to row.getString("display_name"), "role" to row.getString("role"), "state" to row.getString("state"),
        "joinedAt" to row.getObject("joined_at", OffsetDateTime::class.java).toInstant(),
        "endedAt" to row.getObject("ended_at", OffsetDateTime::class.java)?.toInstant()
    )

    private companion object {
        const val MEMBER_SELECT = """SELECT m.id,m.group_id,m.user_id,u.display_name,m.role,m.state,m.joined_at,m.ended_at
            FROM memberships m JOIN users u ON u.id=m.user_id"""
    }
}
