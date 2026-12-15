package ru.ngknn.nibby.data.remote.http

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Invocation
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import ru.ngknn.nibby.domain.model.DomainError
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Формат JSON Nibby API */
internal val wireJson = Json { ignoreUnknownKeys = true }

internal const val MAX_ERROR_BYTES = 64L * 1024

/** Проверяет наличие подключения перед выполнением HTTP */
internal fun interface NetworkStatus {
    /** Сеть без проверки интернета тоже может обслуживать локальный API */
    fun isConnected(): Boolean

    /** Наблюдает переходы между отсутствием сети, подключением и проверенной сетью */
    fun observe(): Flow<NetworkAvailability> =
        flow { emit(if (isConnected()) NetworkAvailability.CONNECTED else NetworkAvailability.OFFLINE) }
}

/** Состояние сети для повторной загрузки активных чтений */
internal enum class NetworkAvailability { OFFLINE, CONNECTED, VALIDATED }

/** Состояние отправки одной попытки и проверка доступа к ее токену */
internal class RequestAttempt(
    val bearer: (() -> String)? = null,
    val command: CommandCall? = null,
) {
    @Volatile
    var started: Boolean = false
}

/** Остановка запроса до отправки с известной причиной */
internal class RequestRejected(
    val error: DomainError,
) : IOException()

/** Формирует клиента для одного адреса и набора тайм-аутов */
internal fun httpClient(
    baseUrl: HttpUrl,
    debug: Boolean = false,
    callSeconds: Long = 50,
    readSeconds: Long = 45,
    writeLog: (String) -> Unit = {},
): OkHttpClient =
    OkHttpClient
        .Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .readTimeout(readSeconds, TimeUnit.SECONDS)
        .callTimeout(callSeconds, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .eventListener(
            object : EventListener() {
                override fun requestHeadersStart(call: Call) {
                    call.request().tag(RequestAttempt::class.java)?.started = true
                }
            },
        ).addInterceptor(safeLogging(debug, writeLog))
        .addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            if (url.scheme != baseUrl.scheme || url.host != baseUrl.host || url.port != baseUrl.port ||
                !url.encodedPath.startsWith(baseUrl.encodedPath)
            ) {
                throw RequestRejected(DomainError.Protocol())
            }
            val attempt = request.tag(RequestAttempt::class.java) ?: throw RequestRejected(DomainError.Protocol())
            attempt.command?.verify(request)
            val bearer = attempt.bearer?.invoke()
            val authorized =
                if (bearer == null) {
                    request
                } else {
                    request.newBuilder().header("Authorization", "Bearer $bearer").build()
                }
            val response = chain.proceed(authorized)
            val body = response.body
            if (!response.isSuccessful && body != null) {
                val mediaType = body.contentType()
                // Retrofit буферизует тело ошибки, поэтому ограничиваем его до чтения в Retrofit
                val limited =
                    body.use {
                        val source = it.source()
                        if (source.request(MAX_ERROR_BYTES + 1)) byteArrayOf() else source.readByteArray()
                    }
                response.newBuilder().body(limited.toResponseBody(mediaType)).build()
            } else {
                response
            }
        }.addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            // OkHttp может сам повторить 503 с Retry-After: 0
            if (response.code == 503 && response.header("Retry-After")?.toIntOrNull() == 0) {
                response.newBuilder().header("Retry-After", "1").build()
            } else {
                response
            }
        }.build()

/** Создает Retrofit с типизированным преобразованием JSON */
internal fun retrofit(
    baseUrl: HttpUrl,
    client: OkHttpClient,
    json: Json = wireJson,
): Retrofit =
    Retrofit
        .Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .validateEagerly(true)
        .build()

private fun safeLogging(
    debug: Boolean,
    write: (String) -> Unit,
): Interceptor =
    Interceptor { chain ->
        val request = chain.request()
        val operation = request.operationName()
        val startedAt = System.nanoTime()

        fun elapsed() = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        try {
            val response = chain.proceed(request)
            if (debug || !response.isSuccessful) {
                val trace =
                    if (response.isSuccessful) {
                        null
                    } else {
                        response.body?.let {
                            decodeProblem(wireJson, it.source().peek().readUtf8())?.traceId?.let(::parseTraceId)
                        }
                    }
                write("$operation status=${response.code} durationMs=${elapsed()}" + (trace?.let { " traceId=$it" } ?: ""))
            }
            response
        } catch (error: IOException) {
            write("$operation status=unavailable durationMs=${elapsed()}")
            throw error
        }
    }

private fun Request.operationName(): String =
    tag(Invocation::class.java)?.method()?.let { "${it.declaringClass.simpleName}.${it.name}" } ?: "NibbyApi"
