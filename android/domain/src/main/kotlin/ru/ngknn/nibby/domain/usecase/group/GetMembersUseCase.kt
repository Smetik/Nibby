package ru.ngknn.nibby.domain.usecase.group

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает страницу участников с выбранным статусом */
class GetMembersUseCase(
    private val repository: HouseholdRepository,
) {
    /** Возвращает поток страницы [page] с членствами в состоянии [state] */
    operator fun invoke(
        groupId: GroupId,
        state: MembershipState = MembershipState.ACTIVE,
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<Membership>>> = observePage(page) { repository.observeMembers(groupId, state, page) }
}
