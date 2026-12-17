package ru.ngknn.nibby.presentation

import ru.ngknn.nibby.domain.model.CatalogUnavailableReason
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.RuleViolationReason

/** Возвращает причину для отображения без изменения исхода команды */
internal fun Outcome<*>.problemOrNull(): DomainError? =
    when (this) {
        is Outcome.Failure -> error
        is Outcome.Indeterminate -> cause
        is Outcome.Success -> null
    }

/** Подбирает локализованную подпись для доменной ошибки */
internal fun DomainError.messageRes(): Int =
    when (this) {
        DomainError.Offline -> {
            R.string.offline_error
        }

        DomainError.Timeout -> {
            R.string.timeout_error
        }

        DomainError.LocalStorage -> {
            R.string.storage_error
        }

        is DomainError.InvalidCredentials -> {
            R.string.login_invalid_credentials
        }

        is DomainError.Validation -> {
            R.string.login_invalid_input
        }

        is DomainError.Forbidden, is DomainError.NotFound -> {
            R.string.access_error
        }

        is DomainError.SessionExpired, is DomainError.SessionRequired, DomainError.AccountChanged -> {
            R.string.session_error
        }

        is DomainError.VersionConflict, is DomainError.PeriodChanged, is DomainError.StaleRequest -> {
            R.string.form_changed
        }

        is DomainError.InvalidState -> {
            R.string.rule_denied
        }

        is DomainError.InsufficientStock -> {
            R.string.stock_insufficient
        }

        is DomainError.DebtChanged -> {
            R.string.debt_changed
        }

        is DomainError.EmailAlreadyUsed -> {
            R.string.email_used
        }

        is DomainError.InvalidResetToken -> {
            R.string.reset_expired
        }

        is DomainError.InvalidInvitation -> {
            R.string.invitation_invalid
        }

        is DomainError.RuleViolation -> {
            reason.messageRes()
        }

        is DomainError.NumericOverflow -> {
            R.string.numeric_invalid
        }

        is DomainError.CommandKeyConflict -> {
            R.string.command_conflict
        }

        DomainError.CameraPermissionDenied -> {
            R.string.camera_permission_denied
        }

        DomainError.CameraUnavailable -> {
            R.string.camera_unavailable
        }

        DomainError.TransportFailure -> {
            R.string.transport_error
        }

        is DomainError.CatalogNotFound -> {
            R.string.catalog_not_found
        }

        is DomainError.CatalogUnavailable -> {
            if (reason == CatalogUnavailableReason.TIMEOUT) R.string.timeout_error else R.string.catalog_unavailable
        }

        else -> {
            R.string.server_error
        }
    }

private fun RuleViolationReason.messageRes(): Int =
    when (this) {
        RuleViolationReason.CANCELLATION_FORBIDDEN, RuleViolationReason.FORMER_MEMBER_RESTORATION -> R.string.cancel_blocked
        RuleViolationReason.EDIT_FORBIDDEN, RuleViolationReason.DELETE_FORBIDDEN -> R.string.purchase_change_blocked
        RuleViolationReason.COST_ALLOCATION_CONFLICT -> R.string.rule_denied
        RuleViolationReason.DEBTS_NOT_SETTLED -> R.string.settle_before_leaving
        RuleViolationReason.STOCK_NOT_RESOLVED -> R.string.resolve_stock_before_leaving
        RuleViolationReason.ADMIN_TRANSFER_REQUIRED -> R.string.transfer_before_leaving
    }
