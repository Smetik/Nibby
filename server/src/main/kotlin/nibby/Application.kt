package nibby

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.routing.*
import kotlinx.coroutines.CancellationException
import nibby.auth.*
import nibby.buyout.buyoutRoutes
import nibby.catalog.*
import nibby.core.*
import nibby.finance.financeRoutes
import nibby.groups.groupRoutes
import nibby.stock.stockRoutes
import java.sql.SQLException
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

fun main() {
    val env = System.getenv()
    val jwt = requireNotNull(env["JWT_SECRET"]) { "Задайте JWT_SECRET" }
    val url = env["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/nibby"
    val user = env["DATABASE_USER"] ?: "nibby"
    val password = requireNotNull(env["DATABASE_PASSWORD"]) { "Задайте DATABASE_PASSWORD" }
    val migrate = env["DATABASE_MIGRATE"]?.toBooleanStrict() ?: false

    val store = Store(url, user, password)

    try {
        if (migrate) migrateDatabase(url, user, password)
    } catch (e: Exception) {
        store.close()
        throw e
    }

    val mail = env["NOTISEND_API_KEY"]?.takeIf(String::isNotBlank)?.let { key ->
        val template = requireNotNull(env["NOTISEND_RESET_TEMPLATE_ID"]?.toLongOrNull()) {
            "Укажите ID отправки по шаблону NotiSend"
        }
        NotiSendResetMail(key, template, java.net.URI.create(env.getValue("PASSWORD_RESET_URL")))
    }
    embeddedServer(Netty, host = env["HTTP_HOST"] ?: "127.0.0.1", port = env["HTTP_PORT"]?.toInt() ?: 8080) {
        monitor.subscribe(ApplicationStopped) { store.close(); mail?.close() }
        val agent = env["OFF_USER_AGENT"]?.takeIf(String::isNotBlank) ?: defaultCatalogAgent
        val catalog = Catalog(OpenFoodFacts(agent),
            capacity = env["OFF_CACHE_SIZE"]?.toInt() ?: 512,
            ttl = (env["OFF_CACHE_TTL_SECONDS"]?.toLong() ?: 3600).seconds)
        nibbyModule(store, jwt, mail ?: ResetMail { _, _ -> environment.log.warn("NotiSend не настроен.") }, catalog)
    }.start(wait = true)
}

internal fun Application.nibbyModule(
    store: Store, secret: String, mail: ResetMail,
    catalog: Catalog = Catalog(OpenFoodFacts(defaultCatalogAgent))
) {
    attributes.put(StoreKey, store)
    val auth = Auth(store, secret, mail)
    val loginLimit = RateLimit(10)
    val registerLimit = RateLimit(10)
    val refreshLimit = RateLimit(30)
    val resetRequestLimit = RateLimit(5)
    val resetLimit = RateLimit(10)
    val catalogLimit = RateLimit(30)
    install(RequestLog)
    install(StatusPages) {
        exception<ApiError> { call, error -> call.send(error.reply) }
        exception<Throwable> { call, error ->
            if (error is CancellationException) throw error
            val sql = generateSequence(error) { it.cause }.filterIsInstance<SQLException>().firstOrNull()
            if (error is ArithmeticException || sql?.sqlState == "22003") {
                call.send(errorReply(422, "INTEGER_OVERFLOW", "Результат вне диапазона int64."))
            } else {
                val reply = errorReply(500, "INTERNAL_ERROR", "Операцию не удалось выполнить.")
                this@nibbyModule.environment.log.error("Ошибка операции Nibby {} ({}, SQLSTATE={})",
                    reply.body, error.javaClass.simpleName, sql?.sqlState)
                call.send(reply)
            }
        }
        status(HttpStatusCode.NotFound) { call, _ -> call.send(errorReply(404, "NOT_FOUND", "Объект не найден.")) }
    }
    install(Authentication) {
        jwt {
            verifier(auth.verifier)
            validate { jwt ->
                val user = runCatching { UUID.fromString(jwt.payload.subject) }.getOrNull()
                val sid = runCatching { UUID.fromString(jwt.payload.getClaim("sid").asString()) }.getOrNull()
                if (user == null || sid == null) null else Session(user, sid)
            }
            challenge { _, _ -> call.send(errorReply(401, "UNAUTHENTICATED", "Войдите в аккаунт.")) }
        }
    }
    routing {
        route("/api/v1") {
            route("auth") {
                post("register") {
                    call.enforce(registerLimit)
                    val body = call.input("email", "displayName", "password")
                    call.send(auth.register(body.str("email", 3, 254), body.str("displayName", 1, 80), body.str("password", 12, 128)))
                }
                post("login") {
                    call.enforce(loginLimit)
                    val body = call.input("email", "password")
                    call.send(auth.login(body.str("email", 3, 254), body.str("password", 1, 128)))
                }
                post("refresh") {
                    call.enforce(refreshLimit)
                    call.send(auth.refresh(call.input("refreshToken").str("refreshToken", 32, 256)))
                }
                post("password-reset-requests") {
                    call.enforce(resetRequestLimit)
                    call.send(auth.requestReset(call.input("email").str("email", 3, 254)))
                }
                post("password-resets") {
                    call.enforce(resetLimit)
                    val body = call.input("token", "newPassword")
                    call.send(auth.reset(body.str("token", 32, 256), body.str("newPassword", 12, 128)))
                }
            }
            authenticate {
                post("auth/logout") {
                    val session = call.session()
                    store.run(true) { requireSession(session) }
                    call.send(auth.logout(session))
                }
                get("me") { call.readUser { profile(it) } }
                catalogRoutes(catalog, catalogLimit)
                groupRoutes()
                stockRoutes()
                financeRoutes()
                buyoutRoutes()
            }
        }
    }
}

private const val defaultCatalogAgent = "Nibby/1.0 (https://github.com/Smetik/Nibby)"
