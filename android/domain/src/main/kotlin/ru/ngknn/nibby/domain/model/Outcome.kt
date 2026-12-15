package ru.ngknn.nibby.domain.model

import java.time.Instant

/** Результат одноразового действия */
sealed interface Outcome<out T> {
    /** Подтвержденное значение */
    data class Success<T>(
        val value: T,
    ) : Outcome<T>

    /**
     * Известная причина отказа
     *
     * Ответ сервера может содержать уже сохраненный статус запроса
     */
    data class Failure(
        val error: DomainError,
    ) : Outcome<Nothing>

    /**
     * Команда могла выполниться, но ее результат неизвестен
     *
     * Например, ответ потерян после отправки или сервер еще обрабатывает команду
     * При ручном повторе используйте исходный [CommandContext] и те же параметры
     */
    data class Indeterminate(
        val cause: DomainError,
    ) : Outcome<Nothing>
}

/**
 * Состояние чтения в пределах одной сессии, области и параметров запроса
 *
 * Новая подписка запрашивает обновление. Существующая подписка получает новые снимки
 * после инвалидации. Потеря доступа закрывает прежний снимок, отмена сбора прерывает чтение
 */
sealed interface ReadState<out T> {
    /** Первая загрузка без доступного снимка */
    data object Loading : ReadState<Nothing>

    /** Подтвержденный снимок и состояние его обновления */
    data class Data<T>(
        val snapshot: ReadSnapshot<T>,
        val freshness: Freshness,
        val staleReason: StaleReason? = null,
        val refreshError: DomainError? = null,
    ) : ReadState<T> {
        init {
            require((freshness == Freshness.STALE) == (staleReason != null))
            require(staleReason != StaleReason.REFRESH_FAILED || refreshError != null)
            require(freshness != Freshness.CURRENT || refreshError == null || refreshError == DomainError.LocalStorage)
        }
    }

    /** Доступного снимка нет */
    data class Unavailable(
        val error: DomainError,
    ) : ReadState<Nothing>
}

/**
 * Подтвержденное значение и метаданные его загрузки
 *
 * [fetchedAt] фиксирует получение ответа, [serverAsOf] хранит время серверного снимка при его наличии
 * [isPersisted] показывает, что снимок доступен из локального хранилища при сохранении доступа
 */
data class ReadSnapshot<T>(
    val value: T,
    val fetchedAt: Instant,
    val serverAsOf: Instant? = null,
    val isPersisted: Boolean = false,
) {
    /** Время серверного снимка или время получения ответа */
    val confirmedAt: Instant get() = serverAsOf ?: fetchedAt
}

/** Актуальность снимка по политике репозитория */
enum class Freshness { CURRENT, STALE }

/** Причина устаревания снимка */
enum class StaleReason { CHECKING, OFFLINE, INVALIDATED, EXPIRED, REFRESH_FAILED }
