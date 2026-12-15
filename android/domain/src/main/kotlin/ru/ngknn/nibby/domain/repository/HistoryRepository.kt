package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryFilter

/** Снимки журнала по группе, партии, автору и периоду */
interface HistoryRepository {
    /** Наблюдает страницу событий в серверном порядке */
    fun observeHistory(
        groupId: GroupId,
        filter: HistoryFilter,
        page: PageRequest,
    ): Flow<ReadState<Page<HistoryEvent>>>
}
