package ru.ngknn.nibby.domain.model

import java.time.Instant
import java.util.Collections
import java.util.UUID

/** Идентификатор аккаунта, общий для всех его членств */
@JvmInline
value class UserId(
    val value: UUID,
)

/** Идентификатор группы */
@JvmInline
value class GroupId(
    val value: UUID,
)

/** Идентификатор отдельного периода членства */
@JvmInline
value class MembershipId(
    val value: UUID,
)

/** Идентификатор партии покупки */
@JvmInline
value class LotId(
    val value: UUID,
)

/** Идентификатор учетного периода партии */
@JvmInline
value class PeriodId(
    val value: UUID,
)

/** Идентификатор списания, отмены, распоряжения или передачи запаса */
@JvmInline
value class StockOperationId(
    val value: UUID,
)

/** Идентификатор начисления */
@JvmInline
value class ChargeId(
    val value: UUID,
)

/** Идентификатор запроса возврата или прощения */
@JvmInline
value class DebtOperationId(
    val value: UUID,
)

/** Идентификатор предложения выкупа */
@JvmInline
value class BuyoutId(
    val value: UUID,
)

/** Идентификатор связи погашения с начислением */
@JvmInline
value class AllocationId(
    val value: UUID,
)

/** Идентификатор взаимозачета */
@JvmInline
value class OffsetId(
    val value: UUID,
)

/** Идентификатор события истории */
@JvmInline
value class HistoryEventId(
    val value: UUID,
)

/** Ключ одного пользовательского намерения */
@JvmInline
value class CommandId(
    val value: UUID,
)

/**
 * Ключ и аккаунт групповой команды
 *
 * Перед отправкой репозиторий сверяет [accountId] с текущей сессией
 * При ручном повторе [commandId], окружение и параметры запроса остаются прежними
 */
data class CommandContext(
    val commandId: CommandId,
    val accountId: UserId,
)

/** Неотрицательная сумма в копейках */
@JvmInline
value class MoneyMinor(
    val value: Long,
) {
    init {
        require(value >= 0)
    }
}

/** Неотрицательное количество в базовой единице партии */
@JvmInline
value class Quantity(
    val value: Long,
) {
    init {
        require(value >= 0)
    }
}

/** Базовая единица количества */
enum class ProductUnit { G, ML, PCS }

/** Положительная версия подтвержденного ресурса */
@JvmInline
value class ResourceVersion(
    val value: Long,
) {
    init {
        require(value > 0)
    }
}

/** Штрихкод из 8–14 ASCII-цифр с сохранением ведущих нулей */
@JvmInline
value class Barcode(
    val value: String,
) {
    init {
        require(isBarcode(value))
    }
}

/** Код приглашения с сохранением регистра */
@JvmInline
value class InvitationCode(
    val value: String,
) {
    init {
        require(value == value.trim() && hasValidText(value, 8..64))
    }

    /** Скрывает код в диагностике */
    override fun toString(): String = "InvitationCode"
}

/** Параметры запроса страницы, проверяемые при вызове UseCase */
data class PageRequest(
    val limit: Int = 20,
    val offset: Int = 0,
)

/** Снимок одной страницы в серверном порядке */
@ConsistentCopyVisibility
data class Page<T> private constructor(
    val items: List<T>,
    val nextOffset: Int?,
    val asOf: Instant,
) {
    /** Сервер не выдал смещение следующей страницы */
    val isLastPage: Boolean get() = nextOffset == null

    /** Фабрика страницы */
    companion object {
        /**
         * Копирует [items], сохраняя порядок сервера
         *
         * @throws IllegalArgumentException если [nextOffset] отрицательный
         */
        fun <T> create(
            items: List<T>,
            nextOffset: Int?,
            asOf: Instant,
        ): Page<T> {
            require(nextOffset == null || nextOffset >= 0)
            return Page(immutableList(items), nextOffset, asOf)
        }
    }
}

internal fun isBarcode(value: String): Boolean = value.length in 8..14 && value.all { it in '0'..'9' }

internal fun hasValidText(
    value: String,
    length: IntRange,
): Boolean =
    value.codePointCount(0, value.length) in length &&
        value.codePoints().noneMatch { it == 0 || it in 0xD800..0xDFFF }

internal fun <T> immutableList(items: List<T>): List<T> = Collections.unmodifiableList(ArrayList(items))
