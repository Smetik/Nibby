package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.validation.localValidation
import ru.ngknn.nibby.domain.validation.pageIssues

internal inline fun <T> observePage(
    page: PageRequest,
    observe: () -> Flow<ReadState<T>>,
): Flow<ReadState<T>> {
    val issues = pageIssues(page)
    return if (issues.isEmpty()) observe() else flowOf(ReadState.Unavailable(localValidation(issues)))
}
