package ru.ngknn.nibby.presentation.flow

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.transformLatest
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason

/** Ждет результат обновления, пропуская промежуточный кеш */
internal suspend fun <T> Flow<ReadState<T>>.serverRead(): ReadState<T>? =
    firstOrNull {
        when (it) {
            ReadState.Loading -> false
            is ReadState.Unavailable -> it.error !is DomainError.Forbidden || it.error.remote != null
            is ReadState.Data -> it.staleReason !in setOf(StaleReason.CHECKING, StaleReason.INVALIDATED)
        }
    }

/** Принимает актуальный ответ или подтвержденное отсутствие ресурса */
internal suspend fun Flow<ReadState<*>>.confirmedByServer(allowMissing: Boolean = false): Boolean =
    when (val read = serverRead()) {
        is ReadState.Data -> read.freshness == Freshness.CURRENT
        is ReadState.Unavailable -> allowMissing && read.error is DomainError.NotFound && read.error.remote != null
        else -> false
    }

/** Читает страницы по смещениям и сохраняет актуальность общего снимка */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> allPages(read: (PageRequest) -> Flow<ReadState<Page<T>>>): Flow<ReadState<List<T>>> {
    fun page(offset: Int): Flow<ReadState<List<T>>> =
        read(PageRequest(100, offset)).transformLatest { result ->
            when (result) {
                ReadState.Loading -> {
                    emit(ReadState.Loading)
                }

                is ReadState.Unavailable -> {
                    emit(result)
                }

                is ReadState.Data -> {
                    val current = result.snapshot.value
                    val next = current.nextOffset
                    when {
                        next == null -> {
                            emit(
                                ReadState.Data(
                                    result.snapshot.withValue(current.items),
                                    result.freshness,
                                    result.staleReason,
                                    result.refreshError,
                                ),
                            )
                        }

                        next <= offset -> {
                            emit(ReadState.Unavailable(DomainError.Protocol()))
                        }

                        else -> {
                            page(next).collect { rest ->
                                when (rest) {
                                    ReadState.Loading -> {
                                        emit(ReadState.Loading)
                                    }

                                    is ReadState.Unavailable -> {
                                        emit(rest)
                                    }

                                    is ReadState.Data -> {
                                        val status = if (result.freshness == Freshness.STALE) result else rest
                                        emit(
                                            ReadState.Data(
                                                result.snapshot.withValue(current.items + rest.snapshot.value),
                                                status.freshness,
                                                status.staleReason,
                                                status.refreshError,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    return page(0)
}

private fun <T> ReadSnapshot<*>.withValue(value: T) = ReadSnapshot(value, fetchedAt, serverAsOf, isPersisted)
