package nibby.core

import io.ktor.server.application.*
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.request.*
import io.ktor.util.*

private val started = AttributeKey<Long>("nibby.request.started")
internal val errorTrace = AttributeKey<String>("nibby.error.trace")

internal val RequestLog = createApplicationPlugin("NibbyRequestLog") {
    val log = application.environment.log
    onCall { call -> call.attributes.put(started, System.nanoTime()) }
    on(ResponseSent) { call ->
        val elapsed = (System.nanoTime() - call.attributes[started]) / 1_000_000
        log.info("HTTP {} {} durationMs={} traceId={}", call.request.httpMethod.value,
            call.response.status()?.value, elapsed, call.attributes.getOrNull(errorTrace) ?: "-")
    }
}
