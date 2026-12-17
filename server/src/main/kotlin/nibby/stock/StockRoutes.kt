package nibby.stock

import io.ktor.server.application.*
import io.ktor.server.routing.*
import nibby.core.*

fun Route.stockRoutes() {
    route("groups/{groupId}") {
        get("purchases") {
            val page = call.paging()
            val query = call.request.queryParameters
            val stock = query["stock"] ?: "AVAILABLE"
            val name = query["q"]
            val owner = query["ownerKind"]
            val ownerId = query["ownerUserId"]?.let { parseId(it, "ownerUserId") }
            val mode = query["mode"]
            if (stock !in listOf("AVAILABLE", "ALL")) invalid("Неизвестный фильтр stock")
            if (name != null && (name.codePointCount(0, name.length) > 160 || '\u0000' in name)) invalid("Слишком длинная строка поиска")
            if (owner != null && owner !in listOf("GROUP", "USER")) invalid("Неизвестный владелец")
            if (mode != null && mode !in listOf("PERSONAL", "EQUAL", "BY_CONSUMPTION")) invalid("Неизвестный режим")
            call.readGroup { group, _ -> listStock(group, page, stock, name, owner, ownerId, mode) }
        }
        post("purchases") {
            val body = call.input("name", "unit", "barcode", "quantity", "totalCostMinor", "purchaseDate",
                "payerUserId", "mode", "participantUserIds")
            call.groupCommand("createPurchase", body) { group, actor ->
                val result = createPurchase(group, actor, body)
                Reply(201, result, "/api/v1/groups/$group/purchases/${result.uuid("id")}")
            }
        }
        route("purchases/{lotId}") {
            get {
                val id = call.pathId("lotId")
                call.readGroup { group, _ -> lotJson(lot(group, id)) }
            }
            patch {
                val id = call.pathId("lotId")
                val body = call.input("changeKind", "expectedVersion", "name", "barcode", "purchaseDate",
                    "quantity", "totalCostMinor", "mode", "participantUserIds")
                call.groupCommand("updatePurchase", body) { group, actor -> Reply(200, updatePurchase(group, actor, id, body)) }
            }
            delete {
                val id = call.pathId("lotId")
                val version = call.request.queryParameters["expectedVersion"]?.toLongOrNull()?.takeIf { it > 0 }
                    ?: invalid("Укажите допустимую версию")
                call.groupCommand("deletePurchase", obj()) { group, actor ->
                    deletePurchase(group, actor, id, version)
                    Reply(204)
                }
            }
            get("consumptions/preview") {
                val id = call.pathId("lotId")
                val query = call.request.queryParameters
                val period = parseId(query["periodId"], "periodId")
                val quantity = query["quantity"]?.toLongOrNull()?.takeIf { it > 0 }
                    ?: invalid("Укажите допустимое количество")
                call.readGroup { group, actor -> previewConsumption(group, actor, id, period, quantity) }
            }
            post("consumptions") {
                val id = call.pathId("lotId")
                val body = call.input("periodId", "quantity", "expectedCostMinor", "expectedBalanceAfterMinor")
                call.groupCommand("consume", body) { group, actor ->
                    val result = consume(group, actor, id, body)
                    Reply(201, result, "/api/v1/groups/$group/history?lotId=$id")
                }
            }
            post("dispositions") {
                val id = call.pathId("lotId")
                val body = call.input("periodId", "kind", "reason", "quantity")
                call.groupCommand("dispose", body) { group, actor -> Reply(201, dispose(group, actor, id, body), "/api/v1/groups/$group/history?lotId=$id") }
            }
        }
        post("consumptions/{consumptionId}/cancellation") {
            val id = call.pathId("consumptionId")
            val body = call.input("reason")
            call.groupCommand("cancelConsumption", body) { group, actor -> cancelConsumption(group, actor, id, body) }
        }
    }
}
