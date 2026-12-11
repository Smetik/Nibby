package nibby.core

import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.util.*
import kotlinx.serialization.json.*
import nibby.auth.Session
import nibby.auth.requireSession
import java.security.MessageDigest
import java.util.UUID

internal val StoreKey = AttributeKey<Store>("nibby.store")

fun ApplicationCall.session(): Session = principal<Session>() ?: fail(401, "UNAUTHENTICATED", "Войдите в аккаунт.")

suspend fun ApplicationCall.readUser(block: Tx.(UUID) -> JsonElement) {
    val session = session()
    send(Reply(200, application.attributes[StoreKey].run(true) {
        requireSession(session)
        block(session.user)
    }))
}

suspend fun ApplicationCall.readGroup(block: Tx.(UUID, Member) -> JsonElement) {
    val id = pathId("groupId")
    val session = session()
    send(Reply(200, application.attributes[StoreKey].run(true) {
        requireSession(session)
        block(id, member(id, session.user, false))
    }))
}

suspend fun ApplicationCall.groupCommand(
    operation: String, body: JsonObject, admin: Boolean = false,
    authorize: Tx.(UUID, Member) -> Unit = { _, _ -> },
    block: Tx.(UUID, Member) -> Reply
) = command(operation, body, pathId("groupId"), admin, authorize, block, null)

suspend fun ApplicationCall.userCommand(operation: String, body: JsonObject, block: Tx.(UUID) -> Reply) =
    command(operation, body, null, false, { _, _ -> }, null, block)

private suspend fun ApplicationCall.command(
    operation: String, body: JsonObject, group: UUID?, admin: Boolean,
    authorize: Tx.(UUID, Member) -> Unit, groupAction: (Tx.(UUID, Member) -> Reply)?,
    userAction: (Tx.(UUID) -> Reply)?
) {
    val key = request.headers["Idempotency-Key"] ?: fail(400, "IDEMPOTENCY_KEY_REQUIRED", "Передайте Idempotency-Key.")
    val id = parseId(key, "Idempotency-Key")
    val session = session()
    val uri = request.path()
    val query = request.queryParameters.entries().sortedBy { it.key }.map { listOf(it.key, it.value) }
    val hash = MessageDigest.getInstance("SHA-256").digest(obj(
        "path" to uri, "query" to query, "body" to canonical(body)
    ).toString().toByteArray())
    val reply = application.attributes[StoreKey].run {
        requireSession(session)
        val acquired = query("SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))", "${session.user}/$operation/$id") {
            it.getBoolean(1)
        }.single()
        if (!acquired) fail(409, "IDEMPOTENCY_IN_PROGRESS", "Команда с этим ключом ещё выполняется.")
        val saved = query("""SELECT group_id,request_hash,http_status,response_body FROM idempotency_records
            WHERE actor_user_id=? AND operation=? AND key=?""", session.user, operation, id) { row ->
            val json = row.getString(4)?.let { Json.parseToJsonElement(it).jsonObject }
            Receipt(row.getObject(1, UUID::class.java), row.getBytes(2),
                Reply(row.getInt(3), json?.get("body")?.takeUnless { it == JsonNull },
                    (json?.get("location") as? JsonPrimitive)?.contentOrNull))
        }.singleOrNull()
        if (group != null) {
            if (saved != null && operation == "deleteGroup" && saved.group == null && saved.reply.status == 204)
                return@run saved.replay(hash)
            val actor = member(group, session.user, true)
            if (admin && actor.role != "ADMIN") fail(403, "FORBIDDEN", "Действие доступно администратору.")
            authorize(group, actor)
            if (saved != null) return@run saved.replay(hash)
            val result = requireNotNull(groupAction)(this, group, actor)
            save(session.user, if (operation == "deleteGroup") null else group, operation, id, hash, result)
            result
        } else {
            if (saved != null) {
                val receiptGroup = saved.group ?: notFound()
                member(receiptGroup, session.user, true)
                return@run saved.replay(hash)
            }
            val result = requireNotNull(userAction)(this, session.user)
            val resultBody = result.body as JsonObject
            val receiptGroup = parseId((resultBody["groupId"] ?: resultBody["id"])?.jsonPrimitive?.content, "groupId")
            save(session.user, receiptGroup, operation, id, hash, result)
            result
        }
    }
    send(reply)
}

private data class Receipt(val group: UUID?, val hash: ByteArray, val reply: Reply) {
    fun replay(fingerprint: ByteArray): Reply {
        if (!hash.contentEquals(fingerprint)) fail(409, "IDEMPOTENCY_CONFLICT", "Ключ уже использован для другой команды.")
        return reply
    }
}

private fun Tx.save(user: UUID, group: UUID?, operation: String, id: UUID, hash: ByteArray, reply: Reply) {
    exec("""INSERT INTO idempotency_records(actor_user_id,group_id,operation,key,request_hash,http_status,response_body)
        VALUES(?,?,?,?,?,?,?::jsonb)""", user, group, operation, id, hash, reply.status,
        obj("body" to reply.body, "location" to reply.location).toString())
}

private fun canonical(value: JsonElement): JsonElement = when (value) {
    is JsonObject -> JsonObject(value.toSortedMap().mapValues { canonical(it.value) })
    is JsonArray -> JsonArray(value.map(::canonical))
    else -> value
}
