package ru.ngknn.nibby.data.remote.http

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.Response
import ru.ngknn.nibby.data.remote.dto.ProblemDto
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.DateTimeException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Проверяет ответ и различает отказ и неизвестный исход отправленной команды */
@Singleton
internal class HttpExecutor
    @Inject
    constructor(
        private val network: NetworkStatus,
        private val json: Json,
    ) {
        /** Обрабатывает и JSON, и успешный ответ без тела */
        suspend fun <D, T> execute(
            attempt: RequestAttempt,
            mutation: Boolean,
            statuses: Set<Int>,
            conflict: ConflictType = ConflictType.OTHER,
            call: suspend (RequestAttempt) -> Response<D>,
            map: (D?) -> T,
        ): Outcome<T> {
            if (!network.isConnected()) return Outcome.Failure(DomainError.Offline)
            try {
                val response = call(attempt)
                currentCoroutineContext().ensureActive()
                if (response.code() in statuses) return Outcome.Success(map(response.body()))

                val status = response.code()
                val problem = response.errorBody()?.use { decodeProblem(json, it.string()) }
                val error = problemError(status, problem, response.headers()["Retry-After"], conflict)
                return outcome(
                    error,
                    mutation && (
                        error is DomainError.CommandInProgress || status == 408 || status in 500..599 ||
                            status in 200..399
                    ),
                )
            } catch (error: RequestRejected) {
                return Outcome.Failure(error.error)
            } catch (_: IllegalArgumentException) {
                return outcome(DomainError.Protocol(), mutation && attempt.started)
            } catch (_: DateTimeException) {
                return outcome(DomainError.Protocol(), mutation && attempt.started)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                val error =
                    when (failure) {
                        is InterruptedIOException -> DomainError.Timeout
                        is EOFException -> if (attempt.started) DomainError.Protocol() else DomainError.TransportFailure
                        else -> if (!network.isConnected()) DomainError.Offline else DomainError.TransportFailure
                    }
                return outcome(error, mutation && attempt.started)
            }
        }

        private fun outcome(
            error: DomainError,
            indeterminate: Boolean,
        ): Outcome<Nothing> = if (indeterminate) Outcome.Indeterminate(error) else Outcome.Failure(error)
    }

/** Обрабатывает пустое или поврежденное тело ошибки без вывода текста ответа */
internal fun decodeProblem(
    json: Json,
    body: String,
): ProblemDto? =
    try {
        json.decodeFromString<ProblemDto>(body).takeIf { PROBLEM_CODE.matches(it.code) }
    } catch (_: SerializationException) {
        null
    }

/** Пропускает только UUID в формате, который возвращает API */
internal fun parseTraceId(value: String): UUID? = if (UUID_PATTERN.matches(value)) UUID.fromString(value) else null

private val PROBLEM_CODE = Regex("[A-Z][A-Z_0-9]{0,63}")
private val UUID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
