package ru.ngknn.nibby.domain.fixture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ValidationOrigin

internal fun assertValidation(
    result: Outcome<*>,
    vararg fields: String,
) {
    val error = (result as Outcome.Failure).error as DomainError.Validation
    assertValidation(error, *fields)
}

internal fun assertValidation(
    error: DomainError,
    vararg fields: String,
) {
    val validation = error as DomainError.Validation
    assertEquals(ValidationOrigin.LOCAL, validation.origin)
    assertTrue("Expected ${fields.toList()}, actual ${validation.issues}", validation.issues.map { it.field }.containsAll(fields.toList()))
}
