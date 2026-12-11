package nibby.groups

import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.routing.*
import nibby.core.*
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

fun Route.groupRoutes() {
    val joinByUser = RateLimit(10)
    val joinByAddress = RateLimit(30)
    route("groups") {
        get {
            val page = call.paging()
            call.readUser { user -> GroupRepository(this).list(user, page) }
        }
        post {
            val body = call.input("name")
            val name = body.str("name", 1, 100)
            call.userCommand("createGroup", body) { user -> GroupService(this).create(user, name) }
        }
        post("join") {
            call.enforce(joinByAddress)
            call.enforce(joinByUser, call.session().user.toString())
            val body = call.input("code")
            val code = body.str("code", 8, 64)
            call.userCommand("joinGroup", body) { user -> GroupService(this).join(user, code) }
        }

        route("{groupId}") {
            get {
                call.readGroup { group, actor -> GroupRepository(this).group(group, actor.id, details = true) }
            }
            delete {
                call.groupCommand("deleteGroup", obj(), admin = true) { group, actor -> GroupService(this).delete(group, actor) }
            }
            get("members") {
                val page = call.paging()
                val state = call.request.queryParameters["state"] ?: "ACTIVE"
                if (state !in setOf("ACTIVE", "LEFT", "EXCLUDED")) fail(422, "VALIDATION_ERROR", "Неизвестный статус членства")
                call.readGroup { group, _ -> GroupRepository(this).members(group, state, page) }
            }
            post("invitation/rotate") {
                call.groupCommand("rotateInvitation", obj(), admin = true) { group, actor -> GroupService(this).rotate(group, actor) }
            }
            post("admin-transfer") {
                val body = call.input("targetUserId")
                val target = body.uuid("targetUserId")
                call.groupCommand("transferAdmin", body, admin = true) { group, actor ->
                    GroupService(this).transferAdmin(group, actor, target)
                }
            }
            get("exit-conditions") {
                call.readGroup { group, actor -> GroupService(this).conditions(group, actor).json() }
            }
            post("leave") {
                call.groupCommand("leaveGroup", obj()) { group, actor -> GroupService(this).leave(group, actor) }
            }
            delete("members/{userId}") {
                val user = call.pathId("userId")
                call.groupCommand("excludeMember", obj(), admin = true) { group, actor -> GroupService(this).exclude(group, actor, user) }
            }
            get("history") {
                val page = call.paging()
                val filters = HistoryFilter(call.queryId("lotId"), call.request.queryParameters["kind"],
                    call.queryId("actorUserId"), call.queryTime("from"), call.queryTime("to"))
                call.readGroup { group, _ -> history(group, page, filters) }
            }
        }
    }
}

private fun ApplicationCall.queryId(key: String): UUID? {
    val text = request.queryParameters[key] ?: return null
    val id = runCatching { UUID.fromString(text) }.getOrNull()
    if (id == null || !id.toString().equals(text, ignoreCase = true))
        fail(422, "VALIDATION_ERROR", "Поле $key должно содержать UUID")
    return id
}

private fun ApplicationCall.queryTime(key: String): OffsetDateTime? {
    val text = request.queryParameters[key] ?: return null
    return try {
        OffsetDateTime.parse(text)
    } catch (e: DateTimeParseException) {
        fail(422, "VALIDATION_ERROR", "Поле $key должно содержать дату и время с часовым поясом")
    }
}
