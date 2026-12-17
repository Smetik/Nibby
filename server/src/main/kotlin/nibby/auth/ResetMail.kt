package nibby.auth

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Duration
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import nibby.core.obj
import org.slf4j.LoggerFactory

/** Передает письмо восстановления на асинхронную доставку */
fun interface ResetMail {
    fun enqueue(email: String, token: String)
}

/** Отправляет транзакционное письмо через настроенный шаблон NotiSend */
internal class NotiSendResetMail(
    private val key: String,
    templateId: Long,
    private val resetUrl: URI,
    private val send: (HttpRequest) -> Int = defaultNotiSendTransport(),
) : ResetMail, AutoCloseable {
    init {
        require(key.isNotBlank() && key.all { it in '!'..'~' } && templateId > 0) { "Проверьте настройки NotiSend" }
        require(resetUrl.scheme == "https" && resetUrl.host != null && resetUrl.userInfo == null &&
            resetUrl.rawQuery == null && resetUrl.rawFragment == null) { "Укажите HTTPS-адрес восстановления без параметров" }
    }

    private val endpoint = URI.create("https://api.notisend.ru/v1/email/templates/$templateId/messages")
    private val log = LoggerFactory.getLogger(NotiSendResetMail::class.java)
    private val executor = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, ArrayBlockingQueue(64), { task ->
        Thread(task, "nibby-reset-mail").apply { isDaemon = true }
    }, { _, _ -> log.warn("Очередь писем восстановления переполнена.") })

    override fun enqueue(email: String, token: String) {
        executor.execute {
            try {
                val status = send(request(email, token))
                if (status !in 200..299) log.warn("NotiSend отклонил письмо восстановления, статус {}", status)
            } catch (_: IOException) {
                log.warn("Не удалось связаться с NotiSend для отправки письма восстановления.")
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    internal fun request(email: String, token: String): HttpRequest {
        val link = "$resetUrl?token=${URLEncoder.encode(token, UTF_8)}"
        return HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofSeconds(8))
            .header("Authorization", "Bearer $key")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(obj("to" to email, "params" to obj("reset_url" to link)).toString()))
            .build()
    }

    override fun close() { executor.shutdown() }
}

private fun defaultNotiSendTransport(): (HttpRequest) -> Int {
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    return { client.send(it, HttpResponse.BodyHandlers.discarding()).statusCode() }
}
