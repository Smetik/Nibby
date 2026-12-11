package nibby.groups

import kotlinx.serialization.json.JsonObject
import nibby.buyout.buyoutJson
import nibby.core.Member
import nibby.core.Reply
import nibby.core.Tx
import nibby.core.fail
import nibby.core.obj
import nibby.finance.Ledger
import nibby.stock.takeMemberStock
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

internal data class ExitConditions(
    val debtPairs: List<JsonObject>,
    val ownedRemainders: List<JsonObject>,
    val adminTransferRequired: Boolean,
    val pendingRequests: Long
) {
    fun blocker(): String? = when {
        debtPairs.isNotEmpty() -> "DEBTS_NOT_SETTLED"
        ownedRemainders.isNotEmpty() -> "STOCK_NOT_RESOLVED"
        adminTransferRequired -> "ADMIN_TRANSFER_REQUIRED"
        else -> null
    }

    fun json(): JsonObject = obj(
        "canLeave" to (blocker() == null), "debtPairs" to debtPairs, "ownedRemainders" to ownedRemainders,
        "adminTransferRequired" to adminTransferRequired, "pendingRequests" to pendingRequests
    )
}

internal class GroupService(private val tx: Tx) {
    private val groups = GroupRepository(tx)

    fun create(user: UUID, name: String): Reply {
        val normalized = name.trim()
        if (normalized.isEmpty()) fail(422, "VALIDATION_ERROR", "Введите название группы")
        val group = groups.create(normalized, invitation())
        tx.scope(group)
        val admin = groups.addMember(group, user, "ADMIN")
        tx.event(group, admin, "CREATE_GROUP", "GROUP", group,
            obj("type" to "GROUP", "targetUserId" to user, "afterRole" to "ADMIN", "name" to normalized))
        return Reply(201, groups.group(group, admin), "/api/v1/groups/$group")
    }

    fun join(user: UUID, code: String): Reply {
        val group = groups.lockByInvitation(code)
        tx.scope(group)
        val existing = groups.activeMemberId(group, user)
        if (existing != null) return Reply(200, groups.member(group, existing))
        val member = groups.addMember(group, user, "MEMBER")
        tx.event(group, member, "JOIN_GROUP", "MEMBERSHIP", member,
            obj("type" to "GROUP", "targetUserId" to user, "afterRole" to "MEMBER"))
        return Reply(201, groups.member(group, member), "/api/v1/groups/$group/members")
    }

    fun rotate(group: UUID, actor: Member): Reply {
        requireAdmin(actor)
        val code = invitation()
        tx.exec("UPDATE households SET invitation_code=? WHERE id=?", code, group)
        tx.event(group, actor.id, "ROTATE_INVITATION", "GROUP", group, obj("type" to "GROUP"))
        return Reply(200, obj("code" to code))
    }

    fun transferAdmin(group: UUID, actor: Member, targetUser: UUID): Reply {
        requireAdmin(actor)
        if (actor.userId == targetUser) fail(422, "VALIDATION_ERROR", "Выберите другого участника")
        val target = activeMember(group, targetUser)
        groups.transfer(group, actor.id, target)
        tx.event(group, actor.id, "TRANSFER_ADMIN", "MEMBERSHIP", target,
            obj("type" to "GROUP", "targetUserId" to targetUser, "beforeRole" to "MEMBER", "afterRole" to "ADMIN"))
        return Reply(200, groups.group(group, actor.id))
    }

    fun conditions(group: UUID, actor: Member): ExitConditions = ExitConditions(
        Ledger.debtsFor(tx, group, actor.userId), groups.remainders(group, actor.id), actor.role == "ADMIN",
        Math.addExact(Ledger.pendingCount(tx, group, actor.userId), groups.pendingBuyouts(group, actor.id).size.toLong())
    )

    fun leave(group: UUID, actor: Member): Reply {
        conditions(group, actor).blocker()?.let { blocked(it) }
        endMembership(group, actor, actor.id, actor.userId, "LEFT")
        return Reply(204)
    }

    fun exclude(group: UUID, actor: Member, targetUser: UUID): Reply {
        requireAdmin(actor)
        if (actor.userId == targetUser) fail(403, "FORBIDDEN", "Нельзя исключить себя")
        val member = activeMember(group, targetUser)
        if (Ledger.debtsFor(tx, group, targetUser).isNotEmpty()) blocked("DEBTS_NOT_SETTLED")
        tx.takeMemberStock(group, actor, member)
        endMembership(group, actor, member, targetUser, "EXCLUDED")
        return Reply(204)
    }

    fun delete(group: UUID, actor: Member): Reply {
        requireAdmin(actor)
        if (Ledger.debtsFor(tx, group, null).isNotEmpty()) blocked("DEBTS_NOT_SETTLED")
        if (groups.remainders(group).isNotEmpty()) blocked("STOCK_NOT_RESOLVED")
        tx.exec("SET CONSTRAINTS ALL DEFERRED")
        tx.exec("DELETE FROM households WHERE id=?", group)
        return Reply(204)
    }

    private fun endMembership(group: UUID, actor: Member, member: UUID, user: UUID, newState: String) {
        Ledger.cancelPending(tx, group, user, actor.id)
        for ((request, previousVersion) in groups.pendingBuyouts(group, member)) {
            tx.exec("""UPDATE buyout_requests SET state='CANCELLED',version=version+1,updated_at=clock_timestamp()
                       WHERE group_id=? AND id=?""", group, request)
            tx.event(group, actor.id, "CANCEL_BUYOUT", "BUYOUT", request,
                obj("type" to "BUYOUT", "buyout" to tx.buyoutJson(group, request)),
                beforeVersion = previousVersion, afterVersion = Math.addExact(previousVersion, 1))
        }
        groups.end(group, member, newState)
        val kind = if (newState == "LEFT") "LEAVE_GROUP" else "EXCLUDE_MEMBER"
        tx.event(group, actor.id, kind, "MEMBERSHIP", member, obj("type" to "GROUP", "targetUserId" to user))
    }

    private fun activeMember(group: UUID, user: UUID): UUID = groups.activeMemberId(group, user)
        ?: fail(404, "NOT_FOUND", "Действующее членство не найдено")

    private fun requireAdmin(actor: Member) {
        if (actor.role != "ADMIN") fail(403, "FORBIDDEN", "Требуются права администратора")
    }

    private fun blocked(code: String): Nothing = fail(409, code, when (code) {
        "DEBTS_NOT_SETTLED" -> "Сначала урегулируйте взаимные долги"
        "STOCK_NOT_RESOLVED" -> "Сначала урегулируйте остатки продуктов"
        else -> "Сначала передайте права администратора"
    })

    private companion object {
        val random = SecureRandom()
        fun invitation() = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(18).also(random::nextBytes))
    }
}
