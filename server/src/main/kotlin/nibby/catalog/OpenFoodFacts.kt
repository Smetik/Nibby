package nibby.catalog

import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import nibby.core.fail
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.Dispatchers

internal class OpenFoodFacts(
    private val userAgent: String,
    private val timeout: Duration = Duration.ofSeconds(3),
    private val endpoint: URI = URI.create("https://world.openfoodfacts.org/api/v3/product/"),
    private val client: HttpClient = HttpClient.newBuilder().connectTimeout(timeout).build()
) : ProductNames {
    override suspend fun find(barcode: String): String? {
        require(barcode.matches(barcodePattern))
        val request = HttpRequest.newBuilder(endpoint.resolve("$barcode?fields=product_name_ru,product_name"))
            .header("User-Agent", userAgent).header("Accept", "application/json").timeout(timeout).GET().build()
        val future = client.sendAsync(request, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
        val response = try {
            runInterruptible(Dispatchers.IO) { future.get(timeout.toMillis(), TimeUnit.MILLISECONDS) }
        } catch (_: TimeoutException) {
            timedOut()
        } catch (e: ExecutionException) {
            val causes = generateSequence<Throwable>(e) { it.cause }.toList()
            if (causes.any { it is HttpTimeoutException }) timedOut()
            if (causes.any { it is IOException }) unavailable()
            throw e
        } finally {
            if (!future.isDone) future.cancel(true)
        }
        return productName(response.statusCode(), response.body())
    }
}

internal fun productName(status: Int, body: String): String? {
    if (status == 404) return null
    if (status != 200) unavailable()
    val result = try {
        Json.parseToJsonElement(body) as? JsonObject ?: unavailable()
    } catch (_: SerializationException) { unavailable() }
    val product = result["product"] as? JsonObject ?: unavailable()
    return sequenceOf("product_name_ru", "product_name").mapNotNull { key ->
        (product[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            ?.takeIf { it.isNotEmpty() && '\u0000' !in it }
    }.firstOrNull()
}

private fun timedOut(): Nothing =
    fail(504, "UPSTREAM_TIMEOUT", "Каталог не ответил вовремя. Введите название вручную.")
