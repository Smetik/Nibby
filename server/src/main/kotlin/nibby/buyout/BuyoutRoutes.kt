package nibby.buyout

import io.ktor.server.application.*
import io.ktor.server.routing.*
import nibby.core.*

fun Route.buyoutRoutes() {
    route("groups/{groupId}") {
        post("purchases/{lotId}/buyouts") {
            val body = call.input("sourcePeriodId", "expectedOwnerUserId", "expectedRemainingQuantity", "priceMinor", "newMode", "participantUserIds")
            val proposal = Proposal.from(body)
            val lot = call.pathId("lotId")
            call.groupCommand("proposeBuyout", body) { group, actor -> BuyoutService(this).propose(group, actor, lot, proposal) }
        }
        get("buyouts") {
            val page = call.paging()
            call.readGroup { group, _ -> BuyoutRepository(this).list(group, page) }
        }
        get("buyouts/{buyoutId}") {
            val id = call.pathId("buyoutId")
            call.readGroup { group, _ -> buyoutJson(group, id) }
        }
        post("buyouts/{buyoutId}/actions") {
            val body = call.input("action", "expectedVersion")
            val action = BuyoutAction.entries.find { it.name == body.str("action") } ?: invalid("action")
            val version = body.number("expectedVersion", 1)
            val id = call.pathId("buyoutId")
            call.groupCommand("buyoutAction", body) { group, actor -> BuyoutService(this).act(group, actor, id, action, version) }
        }
    }
}
