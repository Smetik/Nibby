package nibby.auth

import java.io.IOException
import java.net.URI
import java.net.http.HttpRequest
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Flow
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import org.junit.jupiter.api.Test

class NotiSendResetMailTest {
    @Test
    fun sendsAuthenticatedTemplateRequestsAfterTransportFailures() {
        val requests = LinkedBlockingQueue<HttpRequest>()
        var sent = 0
        NotiSendResetMail("test-only", 42, URI("https://example.test/reset")) { request ->
            requests.add(request)
            when (++sent) {
                1 -> throw IOException("offline")
                2 -> 503
                else -> 202
            }
        }.use { mail ->
            repeat(3) { mail.enqueue("user@example.test", "dummy&token") }
            repeat(3) {
                val request = assertNotNull(requests.poll(2, TimeUnit.SECONDS))
                assertEquals(URI("https://api.notisend.ru/v1/email/templates/42/messages"), request.uri())
                assertEquals("POST", request.method())
                assertEquals("Bearer test-only", request.headers().firstValue("Authorization").orElseThrow())
                assertEquals("application/json", request.headers().firstValue("Content-Type").orElseThrow())
                assertEquals(
                    """{"to":"user@example.test","params":{"reset_url":"https://example.test/reset?token=dummy%26token"}}""",
                    request.readBody(),
                )
            }
        }
    }

    @Test
    fun rejectsInsecureResetLinks() {
        assertFailsWith<IllegalArgumentException> {
            NotiSendResetMail("test-only", 42, URI("http://example.test/reset")) { 202 }
        }
    }

    private fun HttpRequest.readBody(): String {
        val result = CompletableFuture<String>()
        val bytes = java.io.ByteArrayOutputStream()
        bodyPublisher().orElseThrow().subscribe(object : Flow.Subscriber<ByteBuffer> {
            override fun onSubscribe(subscription: Flow.Subscription) = subscription.request(Long.MAX_VALUE)
            override fun onNext(item: ByteBuffer) = bytes.write(ByteArray(item.remaining()).also(item::get))
            override fun onError(error: Throwable) { result.completeExceptionally(error) }
            override fun onComplete() { result.complete(bytes.toString(Charsets.UTF_8)) }
        })
        return result.get(2, TimeUnit.SECONDS)
    }
}
