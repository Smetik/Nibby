package ru.ngknn.nibby.domain.usecase.group

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает страницу групп текущего аккаунта */
class GetGroupsUseCase(
    private val repository: HouseholdRepository,
) {
    /** Наблюдает все группы и обновляет снимок при новой подписке */
    fun all(): Flow<ReadState<Page<Group>>> = repository.observeAllGroups()

    /** Возвращает поток страницы, заданной [page], с метаданными актуальности */
    operator fun invoke(page: PageRequest = PageRequest()): Flow<ReadState<Page<Group>>> =
        observePage(page) { repository.observeGroups(page) }
}
