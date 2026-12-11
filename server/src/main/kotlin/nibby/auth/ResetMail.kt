package nibby.auth

import jakarta.mail.Message
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import java.util.Properties
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import org.slf4j.LoggerFactory

fun interface ResetMail {
    fun enqueue(email: String, token: String)
}

class SmtpResetMail(
    host: String, port: String, private val sender: String, private val user: String,
    private val password: String, private val resetUrl: String
) : ResetMail, AutoCloseable {
    private val log = LoggerFactory.getLogger(SmtpResetMail::class.java)
    private val executor = ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, ArrayBlockingQueue(64), { task ->
        Thread(task, "nibby-reset-mail").apply { isDaemon = true }
    }, { _, _ -> log.warn("Очередь писем восстановления переполнена.") })
    private val session = jakarta.mail.Session.getInstance(Properties().apply {
        put("mail.smtp.host", host)
        put("mail.smtp.port", port)
        put("mail.smtp.auth", "true")
        put("mail.smtp.starttls.required", "true")
        put("mail.smtp.ssl.checkserveridentity", "true")
        put("mail.smtp.connectiontimeout", "5000")
        put("mail.smtp.timeout", "5000")
        put("mail.smtp.writetimeout", "5000")
    })

    override fun enqueue(email: String, token: String) {
        executor.execute {
            try {
                val message = MimeMessage(session).apply {
                    setFrom(InternetAddress(this@SmtpResetMail.sender))
                    addRecipient(Message.RecipientType.TO, InternetAddress(email))
                    setSubject("Восстановление пароля Nibby", "UTF-8")
                    setText("Откройте ссылку в течение 30 минут.\n$resetUrl?token=$token", "UTF-8")
                }
                Transport.send(message, user, password)
            } catch (_: jakarta.mail.MessagingException) {
                log.warn("Не удалось доставить письмо восстановления.")
            }
        }
    }

    override fun close() { executor.shutdown() }
}
