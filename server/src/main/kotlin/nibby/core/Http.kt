package nibby.core

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.utils.io.*
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.temporal.TemporalAccessor
import java.util.UUID

data class Reply(val status: Int, val body: JsonElement? = null, val location: String? = null)

class ApiError(val reply: Reply) : RuntimeException()

fun errorReply(status: Int, code: String, message: String, current: JsonObject? = null): Reply {
    val body = obj("code" to code, "message" to message, "traceId" to UUID.randomUUID())
    return Reply(status, if (current == null) body else JsonObject(body + ("current" to current)))
}

fun fail(status: Int, code: String, message: String, current: JsonObject? = null): Nothing =
    throw ApiError(errorReply(status, code, message, current))

fun invalid(field: String): Nothing = fail(422, "VALIDATION_ERROR", "Проверьте поле «$field».")

fun notFound(): Nothing = fail(404, "NOT_FOUND", "Объект не найден.")

fun obj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { it.first to jsonValue(it.second) })

private fun jsonValue(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is UUID, is TemporalAccessor, is String, is Enum<*> -> JsonPrimitive(value.toString())
    is java.sql.Timestamp -> JsonPrimitive(value.toInstant().toString())
    is java.sql.Date -> JsonPrimitive(value.toLocalDate().toString())
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Iterable<*> -> JsonArray(value.map(::jsonValue))
    else -> error("Unsupported JSON value: ${value.javaClass.simpleName}")
}

suspend fun ApplicationCall.input(vararg allowed: String): JsonObject {
    if (!request.contentType().match(ContentType.Application.Json))
        fail(415, "UNSUPPORTED_MEDIA_TYPE", "Ожидается application/json.")
    val limit = 64 * 1024
    val bytes = receiveChannel().readRemaining((limit + 1).toLong()).readByteArray()
    if (bytes.size > limit) fail(413, "PAYLOAD_TOO_LARGE", "Запрос слишком большой.")
    val value = try {
        Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true))
    } catch (_: SerializationException) {
        fail(400, "MALFORMED_JSON", "Некорректный JSON.")
    } catch (_: java.nio.charset.CharacterCodingException) {
        fail(400, "MALFORMED_JSON", "Ожидается текст UTF-8.")
    }
    checkJsonPrimitives(value)
    val body = value as? JsonObject ?: invalid("body")
    if (body.keys.any { it !in allowed }) invalid("body")
    return body
}

private val jsonNumber = Regex("-?(0|[1-9][0-9]*)([.][0-9]+)?([eE][+-]?[0-9]+)?")

private fun checkJsonPrimitives(value: JsonElement, depth: Int = 0) {
    if (depth > 32) fail(400, "MALFORMED_JSON", "Превышена допустимая вложенность JSON.")
    when (value) {
        is JsonObject -> value.values.forEach { checkJsonPrimitives(it, depth + 1) }
        is JsonArray -> value.forEach { checkJsonPrimitives(it, depth + 1) }
        is JsonPrimitive -> if (!value.isString && value !in listOf(JsonNull, JsonPrimitive(true), JsonPrimitive(false)) &&
            !value.content.matches(jsonNumber)) fail(400, "MALFORMED_JSON", "Некорректное значение JSON.")
    }
}

fun JsonObject.str(name: String, min: Int = 1, max: Int = Int.MAX_VALUE): String {
    val value = this[name] as? JsonPrimitive ?: invalid(name)
    if (!value.isString || value.content.codePointCount(0, value.content.length) !in min..max ||
        value.content.codePoints().anyMatch { it == 0 || it in 0xD800..0xDFFF }) invalid(name)
    return value.content
}

fun parseId(value: String?, name: String): UUID {
    val uuid = try { UUID.fromString(value ?: invalid(name)) } catch (_: IllegalArgumentException) { invalid(name) }
    if (!uuid.toString().equals(value, ignoreCase = true)) invalid(name)
    return uuid
}

fun JsonObject.uuid(name: String): UUID = parseId(str(name), name)

fun ApplicationCall.pathId(name: String): UUID = parseId(parameters[name], name)

fun JsonObject.number(name: String, min: Long = 0): Long {
    val value = this[name] as? JsonPrimitive ?: invalid(name)
    if (value.isString || !value.content.matches(Regex("-?(0|[1-9][0-9]*)"))) invalid(name)
    val result = value.content.toLongOrNull() ?: fail(422, "INTEGER_OVERFLOW", "Число вне диапазона int64.")
    if (result < min) invalid(name)
    return result
}

data class Paging(val limit: Int, val offset: Int) {
    fun page(items: List<JsonElement>): JsonObject = obj(
        "items" to items.take(limit),
        "nextOffset" to if (items.size > limit) Math.addExact(offset, limit) else null,
        "asOf" to Instant.now()
    )
}

fun ApplicationCall.paging(): Paging {
    fun int(name: String, default: Int): Int = request.queryParameters[name]?.let { it.toIntOrNull() ?: invalid(name) } ?: default
    val limit = int("limit", 20)
    val offset = int("offset", 0)
    if (limit !in 1..100 || offset < 0) invalid("limit/offset")
    return Paging(limit, offset)
}

suspend fun ApplicationCall.send(reply: Reply) {
    if (reply.status >= 400) {
        val trace = ((reply.body as? JsonObject)?.get("traceId") as? JsonPrimitive)?.contentOrNull
        if (trace != null) attributes.put(errorTrace, trace)
    }
    reply.location?.let { response.header(HttpHeaders.Location, it) }
    val status = HttpStatusCode.fromValue(reply.status)
    if (reply.body == null) respond(status) else respondText(reply.body.toString(), ContentType.Application.Json, status)
}
