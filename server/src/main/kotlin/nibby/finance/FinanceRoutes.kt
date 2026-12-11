package nibby.finance

import io.ktor.server.application.*
import io.ktor.server.routing.*
import nibby.core.*

fun Route.financeRoutes() {
    route("groups/{groupId}") {
        get("debts") {
            val page = call.paging()
            call.readGroup { group, _ -> DebtRead(this, group).balances(page) }
        }
        get("debts/{otherUserId}") {
            val other = call.pathId("otherUserId")
            val page = call.paging()
            call.readGroup { group, actor -> DebtRead(this, group).details(actor.userId, other, page) }
        }
        route("debt-operations") {
            get {
                val page = call.paging()
                val query = call.request.queryParameters
                val other = query["otherUserId"]?.let { parseId(it, "otherUserId") }
                val kind = query["kind"]?.also { requireValue(it, "REPAYMENT", "FORGIVENESS") }
                val state = query["state"]?.also { requireValue(it, "PENDING", "CONFIRMED", "REJECTED", "CANCELLED", "STALE") }
                call.readGroup { group, actor -> DebtRead(this, group).operations(actor.userId, other, kind, state, page) }
            }
            post {
                val body = call.input("kind", "debtorUserId", "creditorUserId", "amountMinor")
                val kind = body.str("kind")
                val debtor = body.uuid("debtorUserId")
                val creditor = body.uuid("creditorUserId")
                val amount = body.number("amountMinor", 1)
                call.groupCommand("createDebtOperation", body) { group, actor ->
                    DebtOperations.create(this, group, actor, kind, debtor, creditor, amount)
                }
            }
            get("{operationId}") {
                val id = call.pathId("operationId")
                call.readGroup { group, _ -> DebtOperations.result(this, DebtOperations.get(this, group, id)) }
            }
            post("{operationId}/decision") {
                val id = call.pathId("operationId")
                val body = call.input("decision", "expectedVersion", "reason")
                val decision = body.str("decision").also { requireValue(it, "CONFIRM", "REJECT") }
                val version = body.number("expectedVersion", 1)
                val reason = if ("reason" in body) body.str("reason", 1, 500) else null
                call.groupCommand("decideDebtOperation", body, authorize = { group, actor ->
                    DebtOperations.requireCreditor(this, group, id, actor)
                }) { group, actor ->
                    DebtOperations.decide(this, group, id, actor, decision == "CONFIRM", version, reason)
                }
            }
        }
    }
}

private fun requireValue(value: String, vararg allowed: String) {
    if (value !in allowed) fail(422, "VALIDATION_ERROR", "Значение поля не входит в допустимый список.")
}
