package ru.ngknn.nibby.domain.model

import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.stock.PeriodState
import java.util.UUID

/** Проблема поля формы или общая ошибка ввода при отсутствии поля */
data class FieldIssue(
    val field: String?,
    val reason: String,
)

/** Источник ошибки проверки */
enum class ValidationOrigin { LOCAL, SERVER }

/** Безопасная диагностика серверной ошибки */
data class RemoteProblem(
    val code: String,
    val traceId: UUID? = null,
)

/** Актуальные сведения из ответа на конфликт */
data class ConflictFacts(
    val resourceId: UUID? = null,
    val state: ConflictState? = null,
    val currentQuantity: Quantity? = null,
    val currentVersion: ResourceVersion? = null,
    val currentDebt: MoneyMinor? = null,
)

/** Состояние ресурса, приложенное к конфликту */
sealed interface ConflictState {
    /** Состояние возврата или прощения */
    data class Debt(
        val value: DebtOperationState,
    ) : ConflictState

    /** Состояние выкупа */
    data class Buyout(
        val value: BuyoutState,
    ) : ConflictState

    /** Состояние периода партии */
    data class Period(
        val value: PeriodState,
    ) : ConflictState

    /** Строковое состояние неизвестного вида */
    data class Other(
        val raw: String,
    ) : ConflictState
}

/** Причина отказа по правилу учета или доступа к действию */
enum class RuleViolationReason {
    CANCELLATION_FORBIDDEN,
    FORMER_MEMBER_RESTORATION,
    EDIT_FORBIDDEN,
    DELETE_FORBIDDEN,
    COST_ALLOCATION_CONFLICT,
    DEBTS_NOT_SETTLED,
    STOCK_NOT_RESOLVED,
    ADMIN_TRANSFER_REQUIRED,
}

/** Причина недоступности каталога */
enum class CatalogUnavailableReason { TIMEOUT, UNAVAILABLE }

/** Ошибка, которую можно обработать в сценарии без сетевых и платформенных типов */
sealed interface DomainError {
    val remote: RemoteProblem? get() = null

    /** Сеть недоступна */
    data object Offline : DomainError

    /** Истекло время ожидания */
    data object Timeout : DomainError

    /** Обмен данными прервался */
    data object TransportFailure : DomainError

    /** Для операции требуется сессия */
    data class SessionRequired(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Сессия истекла или была отозвана */
    data class SessionExpired(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Действие относится к другому аккаунту */
    data object AccountChanged : DomainError

    /** Неверные данные входа */
    data class InvalidCredentials(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Адрес уже зарегистрирован */
    data class EmailAlreadyUsed(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Ссылка восстановления недействительна */
    data class InvalidResetToken(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Код приглашения недействителен */
    data class InvalidInvitation(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Нет доступа к действию */
    data class Forbidden(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Ресурс отсутствует или скрыт сервером */
    data class NotFound(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Ошибка ввода с адресуемыми полями */
    @ConsistentCopyVisibility
    data class Validation private constructor(
        val issues: List<FieldIssue>,
        val origin: ValidationOrigin,
        override val remote: RemoteProblem?,
    ) : DomainError {
        /** Создает ошибки формы из локальной проверки или ответа сервера */
        companion object {
            /** Копирует список проблем для безопасного хранения результата */
            fun create(
                issues: List<FieldIssue>,
                origin: ValidationOrigin,
                remote: RemoteProblem? = null,
            ): Validation = Validation(immutableList(issues), origin, remote)
        }
    }

    /** Число выходит за поддерживаемый диапазон */
    data class NumericOverflow(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Версия ресурса изменилась */
    data class VersionConflict(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Учетный период сменился */
    data class PeriodChanged(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Остатка недостаточно для запрошенного действия */
    data class InsufficientStock(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Текущий долг изменился и сервер отклонил действие */
    data class DebtChanged(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Условия запроса устарели */
    data class StaleRequest(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Действие недоступно в текущем состоянии */
    data class InvalidState(
        val current: ConflictFacts?,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Предметное правило блокирует действие */
    data class RuleViolation(
        val reason: RuleViolationReason,
        override val remote: RemoteProblem? = null,
        val current: ConflictFacts? = null,
    ) : DomainError

    /** Сервер еще обрабатывает команду, результат остается неизвестным */
    data class CommandInProgress(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Ключ уже привязан к другой команде */
    data class CommandKeyConflict(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Сервер ограничил частоту запросов */
    data class RateLimited(
        val retryAfterSeconds: Long?,
        override val remote: RemoteProblem? = null,
    ) : DomainError {
        init {
            require(retryAfterSeconds == null || retryAfterSeconds >= 0)
        }
    }

    /** В каталоге нет продукта с таким штрихкодом */
    data class CatalogNotFound(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Каталог временно недоступен */
    data class CatalogUnavailable(
        val reason: CatalogUnavailableReason,
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Запрос или ответ нарушает контракт */
    data class Protocol(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Сервер сообщил о внутренней ошибке */
    data class ServerFailure(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Сервер вернул неизвестную клиенту ошибку */
    data class UnexpectedRemote(
        override val remote: RemoteProblem? = null,
    ) : DomainError

    /** Операция локального хранилища завершилась ошибкой */
    data object LocalStorage : DomainError

    /** Пользователь не разрешил доступ к камере */
    data object CameraPermissionDenied : DomainError

    /** Камера недоступна */
    data object CameraUnavailable : DomainError
}
