package ru.ngknn.nibby.data.remote.http

import okhttp3.Request
import okio.Buffer
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Связывает ключ с исходным запросом на время работы процесса */
@Singleton
internal class CommandRegistry
    @Inject
    constructor() {
        private val active = mutableSetOf<CommandContext>()
        private val fingerprints = mutableMapOf<CommandContext, ByteArray>()

        /** Не запускает два выполнения одного намерения одновременно */
        @Synchronized
        fun begin(context: CommandContext): CommandCall? = if (active.add(context)) CommandCall(context, this) else null

        /** Фиксирует параметры первого выполнения и сверяет последующие */
        @Synchronized
        fun matches(
            context: CommandContext,
            fingerprint: ByteArray,
        ): Boolean = fingerprints.getOrPut(context) { fingerprint }.contentEquals(fingerprint)

        /** Разрешает ручной повтор после завершения вызова */
        @Synchronized
        fun finish(context: CommandContext) {
            active.remove(context)
        }
    }

/** Проверяет фактические метод, URL, ключ и сериализованное тело */
internal class CommandCall(
    private val context: CommandContext,
    private val registry: CommandRegistry,
) {
    /** Отклоняет изменение команды до отправки */
    fun verify(request: Request) {
        val key = context.commandId.value.toString()
        if (request.header("Idempotency-Key") != key) throw RequestRejected(DomainError.Protocol())
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("${request.method}\n${request.url}\n".toByteArray())
        request.body?.let { body ->
            val buffer = Buffer()
            body.writeTo(buffer)
            digest.update(buffer.readByteArray())
        }
        if (!registry.matches(context, digest.digest())) throw RequestRejected(DomainError.CommandKeyConflict())
    }
}
