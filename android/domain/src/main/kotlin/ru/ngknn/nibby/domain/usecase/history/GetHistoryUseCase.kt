package ru.ngknn.nibby.domain.usecase.history

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.repository.HistoryRepository
import ru.ngknn.nibby.domain.validation.historyIssues
import ru.ngknn.nibby.domain.validation.localValidation
import ru.ngknn.nibby.domain.validation.pageIssues

/** Наблюдает страницу истории в серверном порядке */
class GetHistoryUseCase(
    private val repository: HistoryRepository,
) {
    /** Проверяет интервал и страницу, затем возвращает поток событий по [filter] */
    operator fun invoke(
        groupId: GroupId,
        filter: HistoryFilter = HistoryFilter(),
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<HistoryEvent>>> {
        val issues = pageIssues(page) + historyIssues(filter)
        return if (issues.isEmpty()) {
            repository.observeHistory(groupId, filter, page)
        } else {
            flowOf(ReadState.Unavailable(localValidation(issues)))
        }
    }
}
