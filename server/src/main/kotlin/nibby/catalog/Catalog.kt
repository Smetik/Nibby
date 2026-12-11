package nibby.catalog

import kotlinx.serialization.json.JsonObject
import nibby.core.RateLimit
import nibby.core.fail
import nibby.core.obj
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal val barcodePattern = Regex("[0-9]{8,14}")

internal fun interface ProductNames {
    suspend fun find(barcode: String): String?
}

internal class Catalog(
    private val source: ProductNames,
    private val capacity: Int = 512,
    ttl: Duration = 1.hours,
    private val clock: Clock = Clock.systemUTC(),
    private val upstreamLimit: RateLimit = RateLimit(15)
) {
    private data class Entry(val name: String?, val fetchedAt: Instant)
    private val entries = LinkedHashMap<String, Entry>()
    private val ttlMillis = ttl.inWholeMilliseconds

    init {
        require(capacity > 0 && ttlMillis > 0)
    }

    suspend fun lookup(barcode: String): JsonObject {
        val now = clock.instant()
        val cached = synchronized(entries) {
            entries[barcode]?.takeIf { now.isBefore(it.fetchedAt.plusMillis(ttlMillis)) }
        }
        val entry = cached ?: fetch(barcode)
        val name = entry.name ?: fail(404, "CATALOG_NOT_FOUND", "Товар не найден. Введите название вручную.")
        return obj("barcode" to barcode, "name" to name, "source" to "OPEN_FOOD_FACTS", "fetchedAt" to entry.fetchedAt)
    }

    private suspend fun fetch(barcode: String): Entry {
        if (upstreamLimit.retryAfter("catalog") != null) unavailable()
        val entry = Entry(source.find(barcode), clock.instant())
        synchronized(entries) {
            entries.remove(barcode)
            entries[barcode] = entry
            if (entries.size > capacity) entries.remove(entries.keys.first())
        }
        return entry
    }
}

internal fun unavailable(): Nothing =
    fail(503, "UPSTREAM_UNAVAILABLE", "Каталог временно недоступен. Введите название вручную.")
