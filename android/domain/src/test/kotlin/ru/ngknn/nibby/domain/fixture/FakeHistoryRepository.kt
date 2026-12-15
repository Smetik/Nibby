package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryFilter
import ru.ngknn.nibby.domain.repository.HistoryRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeHistoryRepository : HistoryRepository {
    val calls = Calls()
    var historyFlow: Flow<ReadState<Page<HistoryEvent>>> = flowOf(ReadState.Unavailable(DomainError.Offline))

    override fun observeHistory(
        groupId: GroupId,
        filter: HistoryFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<HistoryEvent>>> {
        calls.record("observeHistory", groupId, filter, page)
        return historyFlow
    }
}
