package ru.ngknn.nibby.data.remote.http

import ru.ngknn.nibby.data.remote.dto.ConflictStateDto
import ru.ngknn.nibby.data.remote.dto.ProblemDto
import ru.ngknn.nibby.domain.model.CatalogUnavailableReason
import ru.ngknn.nibby.domain.model.ConflictFacts
import ru.ngknn.nibby.domain.model.ConflictState
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.FieldIssue
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.RemoteProblem
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.RuleViolationReason
import ru.ngknn.nibby.domain.model.ValidationOrigin
import ru.ngknn.nibby.domain.model.buyout.BuyoutState
import ru.ngknn.nibby.domain.model.finance.DebtOperationState
import ru.ngknn.nibby.domain.model.stock.PeriodState
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** Определяет вид состояния в теле конфликта */
internal enum class ConflictType { OTHER, STOCK, DEBT, BUYOUT }

/** Возвращает безопасную доменную ошибку по статусу и машинному коду */
internal fun problemError(
    status: Int,
    dto: ProblemDto?,
    retryAfter: String?,
    type: ConflictType,
): DomainError {
    if (status in 200..399) return DomainError.Protocol()
    val remote = dto?.let { RemoteProblem(it.code, parseTraceId(it.traceId)) }
    val facts = dto?.current?.toDomain(type)
    val validation = {
        val fields = dto?.fields.orEmpty().map { FieldIssue(it.field, it.reason) }
        DomainError.Validation.create(fields, ValidationOrigin.SERVER, remote)
    }
    return when (status) {
        400, 413, 415, 422 -> {
            when (remote?.code) {
                "INTEGER_OVERFLOW" -> {
                    DomainError.NumericOverflow(remote)
                }

                "IDEMPOTENCY_KEY_REQUIRED", "MALFORMED_JSON", "PAYLOAD_TOO_LARGE", "UNSUPPORTED_MEDIA_TYPE" -> {
                    DomainError.Protocol(remote)
                }

                "INVALID_RESET_TOKEN" -> {
                    DomainError.InvalidResetToken(remote)
                }

                else -> {
                    validation()
                }
            }
        }

        401 -> {
            when (remote?.code) {
                "INVALID_CREDENTIALS" -> DomainError.InvalidCredentials(remote)
                "UNAUTHENTICATED", "INVALID_REFRESH_TOKEN" -> DomainError.SessionExpired(remote)
                else -> DomainError.SessionRequired(remote)
            }
        }

        403 -> {
            DomainError.Forbidden(remote)
        }

        404 -> {
            when (remote?.code) {
                "INVALID_INVITATION" -> DomainError.InvalidInvitation(remote)
                "CATALOG_NOT_FOUND" -> DomainError.CatalogNotFound(remote)
                else -> DomainError.NotFound(remote)
            }
        }

        408 -> {
            DomainError.Timeout
        }

        409 -> {
            when (remote?.code) {
                "EMAIL_EXISTS" -> {
                    DomainError.EmailAlreadyUsed(remote)
                }

                "VERSION_CONFLICT" -> {
                    DomainError.VersionConflict(facts, remote)
                }

                "PERIOD_CHANGED" -> {
                    DomainError.PeriodChanged(facts, remote)
                }

                "INSUFFICIENT_STOCK" -> {
                    DomainError.InsufficientStock(facts, remote)
                }

                "DEBT_CHANGED" -> {
                    DomainError.DebtChanged(facts, remote)
                }

                "STALE_REQUEST" -> {
                    DomainError.StaleRequest(facts, remote)
                }

                "INVALID_STATE" -> {
                    DomainError.InvalidState(facts, remote)
                }

                "IDEMPOTENCY_IN_PROGRESS" -> {
                    DomainError.CommandInProgress(remote)
                }

                "IDEMPOTENCY_CONFLICT" -> {
                    DomainError.CommandKeyConflict(remote)
                }

                else -> {
                    RuleViolationReason.entries.firstOrNull { it.name == remote?.code }?.let {
                        DomainError.RuleViolation(it, remote, facts)
                    } ?: DomainError.UnexpectedRemote(remote)
                }
            }
        }

        429 -> {
            DomainError.RateLimited(retryDelay(retryAfter), remote)
        }

        in 500..599 -> {
            when (remote?.code) {
                "UPSTREAM_TIMEOUT" -> DomainError.CatalogUnavailable(CatalogUnavailableReason.TIMEOUT, remote)
                "UPSTREAM_UNAVAILABLE" -> DomainError.CatalogUnavailable(CatalogUnavailableReason.UNAVAILABLE, remote)
                else -> DomainError.ServerFailure(remote)
            }
        }

        else -> {
            DomainError.UnexpectedRemote(remote)
        }
    }
}

private fun ConflictStateDto.toDomain(type: ConflictType): ConflictFacts =
    ConflictFacts(
        resourceId = parseTraceId(resourceId),
        state = state?.let { conflictState(it, type) },
        currentQuantity = currentQuantity?.takeIf { it >= 0 }?.let(::Quantity),
        currentVersion = currentVersion?.takeIf { it > 0 }?.let(::ResourceVersion),
        currentDebt = currentDebtMinor?.takeIf { it >= 0 }?.let(::MoneyMinor),
    )

private fun conflictState(
    raw: String,
    type: ConflictType,
): ConflictState =
    when (type) {
        ConflictType.BUYOUT -> BuyoutState.entries.firstOrNull { it.name == raw }?.let(ConflictState::Buyout)
        ConflictType.DEBT -> DebtOperationState.entries.firstOrNull { it.name == raw }?.let(ConflictState::Debt)
        ConflictType.STOCK -> PeriodState.entries.firstOrNull { it.name == raw }?.let(ConflictState::Period)
        ConflictType.OTHER -> null
    } ?: ConflictState.Other(raw)

private fun retryDelay(value: String?): Long {
    val header = value?.trim() ?: return 5
    header.toLongOrNull()?.let { return if (it >= 0) it else 5 }
    return try {
        val target = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()
        val remaining = Duration.between(Instant.now(), target)
        if (remaining.isNegative) 0 else remaining.seconds + if (remaining.nano > 0) 1 else 0
    } catch (_: DateTimeParseException) {
        5
    }
}
