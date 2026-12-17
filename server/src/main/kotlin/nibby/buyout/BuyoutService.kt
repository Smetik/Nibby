package nibby.buyout

import kotlinx.serialization.json.*
import nibby.core.*
import nibby.stock.buyoutResult
import nibby.stock.transferBuyout
import java.util.UUID

internal data class Proposal(val source: UUID, val owner: UUID, val quantity: Long, val price: Long,
                             val mode: String, val participants: List<UUID>) {
    companion object {
        fun from(body: JsonObject): Proposal {
            val mode = body.str("newMode")
            if (mode !in setOf("PERSONAL", "BY_CONSUMPTION", "EQUAL")) invalid("newMode")
            val members = if (mode == "EQUAL") {
                val list = body["participantUserIds"] as? JsonArray ?: invalid("participantUserIds")
                val ids = list.map {
                    val text = it as? JsonPrimitive ?: invalid("participantUserIds")
                    if (!text.isString) invalid("participantUserIds")
                    parseId(text.content, "participantUserIds")
                }
                if (ids.isEmpty() || ids.distinct().size != ids.size) invalid("participantUserIds")
                ids
            } else {
                if ("participantUserIds" in body) invalid("participantUserIds")
                emptyList()
            }
            return Proposal(body.uuid("sourcePeriodId"), body.uuid("expectedOwnerUserId"),
                body.number("expectedRemainingQuantity", 1), body.number("priceMinor"), mode, members)
        }
    }
}

internal enum class BuyoutAction(private val from: Set<String>, val next: String, val buyerActs: Boolean = false) {
    ACCEPT(setOf("PROPOSED"), "ACCEPTED"),
    REJECT(setOf("PROPOSED"), "REJECTED"),
    MARK_PAID(setOf("ACCEPTED", "PAYMENT_REJECTED"), "PAYMENT_MARKED", buyerActs = true),
    REJECT_PAYMENT(setOf("PAYMENT_MARKED"), "PAYMENT_REJECTED"),
    CONFIRM_PAYMENT(setOf("PAYMENT_MARKED"), "COMPLETED");

    fun authorize(user: UUID, seller: UUID, buyer: UUID) {
        if (user != (if (buyerActs) buyer else seller)) fail(403, "FORBIDDEN", "Действие доступно другой стороне выкупа")
    }

    fun validateState(state: String) {
        if (state !in from) fail(409, "INVALID_STATE", "Действие недоступно в текущем состоянии выкупа")
    }
}

internal class BuyoutService(private val tx: Tx) {
    private val repo = BuyoutRepository(tx)

    fun propose(group: UUID, actor: Member, lot: UUID, proposal: Proposal): Reply {
        val period = repo.current(group, lot)
        if (period.owner == null || period.remaining == 0L)
            fail(409, "INVALID_STATE", "У партии нет доступного для выкупа остатка владельца")
        if (period.id != proposal.source || period.owner != proposal.owner || period.remaining != proposal.quantity)
            fail(409, "STALE_REQUEST", "Изменились условия выкупа",
                obj("resourceId" to period.id, "currentQuantity" to period.remaining, "state" to period.state))
        if (period.owner == actor.userId) fail(403, "FORBIDDEN", "Нельзя выкупить свой остаток")
        if (repo.hasOpenDeal(group, period.id, period.remaining, actor.id))
            fail(409, "INVALID_STATE", "Для остатка уже есть активное предложение")
        val id = repo.insert(group, actor.id, proposal)
        val result = repo.get(group, id)
        record(actor, "PROPOSE_BUYOUT", result, null)
        return Reply(201, result.json(), "/api/v1/groups/$group/buyouts/$id")
    }

    fun act(group: UUID, actor: Member, id: UUID, action: BuyoutAction, expectedVersion: Long): Reply {
        val request = repo.get(group, id)
        action.authorize(actor.userId, request.seller, request.buyer)
        if (action == BuyoutAction.CONFIRM_PAYMENT && request.state == "COMPLETED")
            return result(request, tx.buyoutResult(group, id))
        if (request.version != expectedVersion)
            fail(409, "VERSION_CONFLICT", "Версия предложения изменилась", current(request))
        action.validateState(request.state)
        if (action == BuyoutAction.ACCEPT && repo.hasOpenDeal(group, request.source, request.quantity))
            fail(409, "INVALID_STATE", "Для остатка уже есть принятая сделка")
        if (action == BuyoutAction.ACCEPT || action == BuyoutAction.CONFIRM_PAYMENT) {
            val period = repo.source(group, request.source)
            if (period.state != "ACTIVE" || period.owner != request.seller || period.remaining != request.quantity ||
                !repo.participantsActive(group, id)) {
                repo.transition(group, id, "STALE")
                val stale = repo.get(group, id)
                record(actor, "STALE_BUYOUT", stale, request.version)
                return errorReply(409, "STALE_REQUEST", "Условия изменились. Нужно новое предложение", current(stale))
            }
        }
        repo.transition(group, id, action.next)
        val transfer = if (action == BuyoutAction.CONFIRM_PAYMENT) {
            tx.transferBuyout(group, actor, request.source, request.quantity, request.buyerMember, request.price,
                request.mode, request.participants, id)
        } else null
        val updated = repo.get(group, id)
        record(actor, "BUYOUT_${action.name}", updated, request.version)
        return result(updated, transfer)
    }

    private fun record(actor: Member, kind: String, request: Buyout, before: Long?) {
        tx.event(request.group, actor.id, kind, "BUYOUT", request.id,
            obj("type" to "BUYOUT", "buyout" to request.json()), quantity = request.quantity, amountMinor = request.price,
            beforeVersion = before, afterVersion = request.version, relatedIds = listOfNotNull(request.source, request.transfer))
    }

    private fun result(request: Buyout, stock: JsonObject?) = Reply(200, obj(
        "buyout" to request.json(), "transfer" to stock?.get("transfer"), "period" to stock?.get("period"),
        "asOf" to request.updatedAt
    ))

    private fun current(request: Buyout) = obj("resourceId" to request.id, "state" to request.state, "currentVersion" to request.version)
}
