package ru.ngknn.nibby.presentation

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.FieldIssue
import ru.ngknn.nibby.domain.model.ValidationOrigin

class UiProblemsTest {
    @Test
    fun mapsErrorsToUserMessagesWithoutServerDetails() {
        val messages =
            mapOf(
                DomainError.Offline to R.string.offline_error,
                DomainError.Timeout to R.string.timeout_error,
                DomainError.LocalStorage to R.string.storage_error,
                DomainError.InvalidCredentials() to R.string.login_invalid_credentials,
                DomainError.Validation.create(
                    listOf(FieldIssue("email", "format")),
                    ValidationOrigin.LOCAL,
                ) to R.string.login_invalid_input,
                DomainError.Forbidden() to R.string.access_error,
                DomainError.NotFound() to R.string.access_error,
                DomainError.SessionExpired() to R.string.session_error,
                DomainError.SessionRequired() to R.string.session_error,
                DomainError.AccountChanged to R.string.session_error,
                DomainError.Protocol() to R.string.server_error,
            )
        for ((problem, label) in messages) assertEquals(label, problem.messageRes())
    }
}
