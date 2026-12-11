package nibby.core

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.response.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class RateLimit(
    private val maximum: Int,
    window: Duration = 1.minutes,
    private val maxKeys: Int = 4096,
    private val nanoTime: () -> Long = System::nanoTime
) {
    private val interval = window.inWholeNanoseconds
    private val hits = mutableMapOf<String, ArrayDeque<Long>>()

    @Synchronized
    fun retryAfter(key: String): Long? {
        val now = nanoTime()
        fun expired(start: Long) = now - start >= interval
        if (key !in hits && hits.size >= maxKeys) {
            hits.values.removeAll { expired(it.last()) }
            if (hits.size >= maxKeys) return seconds(interval)
        }
        val queue = hits.getOrPut(key) { ArrayDeque() }
        while (queue.isNotEmpty() && expired(queue.first())) queue.removeFirst()
        if (queue.size >= maximum) return seconds(interval - (now - queue.first()))
        queue.addLast(now)
        return null
    }

    private fun seconds(nanos: Long) = (nanos - 1) / 1_000_000_000 + 1
}

internal fun ApplicationCall.enforce(limit: RateLimit, key: String = request.local.remoteAddress) {
    val retry = limit.retryAfter(key) ?: return
    response.header(HttpHeaders.RetryAfter, retry.toString())
    fail(429, "RATE_LIMITED", "Слишком много запросов. Попробуйте позже.")
}
