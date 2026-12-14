package nibby.catalog

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive
import nibby.core.ApiError
import nibby.core.RateLimit
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.URI
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.Duration
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds

class CatalogTest {
    @Test
    fun localizedNameTakesPrecedenceAndEmptyNameFallsBack() {
        assertEquals("Молоко", productName(200, """{"product":{"product_name_ru":" Молоко ","product_name":"Milk"}}"""))
        assertEquals("Milk", productName(200, """{"product":{"product_name_ru":" ","product_name":"Milk"}}"""))
        assertNull(productName(200, """{"product":{}}"""))
        assertNull(productName(404, ""))
    }

    @Test
    fun upstreamErrorsAndInvalidJsonAreUnavailable() {
        for ((status, body) in listOf(429 to "", 503 to "", 200 to "{", 200 to """{"product":[]}""")) {
            assertEquals(503, assertFailsWith<ApiError> { productName(status, body) }.reply.status)
        }
    }

    @Test
    fun cacheKeepsFetchTimeAndEvictsOldestEntry() = runBlocking {
        var now = Instant.EPOCH
        var fetched = 0
        val clock = Clock.tick(Clock.systemUTC(), Duration.ofMillis(1))
        val testClock = object : Clock() {
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId) = clock.withZone(zone)
            override fun instant() = now
        }
        val catalog = Catalog(ProductNames { "Товар ${++fetched}" }, capacity = 1, ttl = 10.seconds, clock = testClock)
        val initial = catalog.lookup("12345678")
        now = now.plusSeconds(5)
        assertEquals(initial, catalog.lookup("12345678"))
        now = now.plusSeconds(5)
        assertEquals("Товар 2", catalog.lookup("12345678").getValue("name").jsonPrimitive.content)
        catalog.lookup("12345679")
        assertEquals("Товар 4", catalog.lookup("12345678").getValue("name").jsonPrimitive.content)
    }

    @Test
    fun cachesMissesAndRetriesUpstreamFailures() = runBlocking {
        var calls = 0
        val catalog = Catalog(ProductNames {
            calls++
            if (it == "12345678") null else unavailable()
        })
        repeat(2) { assertEquals(404, assertFailsWith<ApiError> { catalog.lookup("12345678") }.reply.status) }
        repeat(2) { assertEquals(503, assertFailsWith<ApiError> { catalog.lookup("12345679") }.reply.status) }
        assertEquals(3, calls)
    }

    @Test
    fun slidingWindowIsIndependentByKeyAndReclaimsExpiredKeys() {
        var now = 0L
        val limit = RateLimit(2, 10.seconds, 2) { now }
        assertNull(limit.retryAfter("a"))
        now = 9_000_000_000L
        assertNull(limit.retryAfter("a"))
        assertEquals(1, limit.retryAfter("a"))
        assertNull(limit.retryAfter("b"))
        assertEquals(10, limit.retryAfter("c"))
        now = 10_000_000_000L
        assertNull(limit.retryAfter("a"))
        assertEquals(9, limit.retryAfter("a"))
        now = 20_000_000_000L
        assertNull(limit.retryAfter("c"))
    }

    @Test
    fun networkAdapterAppliesTimeoutEvenAfterResponseHeaders() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/product/") { exchange ->
            exchange.use {
                val barcode = it.requestURI.path.substringAfterLast('/')
                val validAgent = it.requestHeaders.getFirst("User-Agent") == "Nibby-test"
                val body = """{"product":{"product_name":"Milk"}}""".toByteArray()
                it.sendResponseHeaders(if (validAgent) 200 else 400, body.size.toLong())
                if (barcode == "12345679") Thread.sleep(950)
                val _ = runCatching { it.responseBody.write(body) }
            }
        }
        server.start()
        try {
            val uri = URI.create("http://127.0.0.1:${server.address.port}/product/")
            val adapter = OpenFoodFacts("Nibby-test", Duration.ofMillis(700), uri)
            assertEquals("Milk", adapter.find("12345678"))
            assertEquals(504, assertFailsWith<ApiError> { adapter.find("12345679") }.reply.status)
        } finally {
            server.stop(0)
        }
    }
}
