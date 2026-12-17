package ru.ngknn.nibby.presentation

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.repository.HouseholdRepository

internal class FakeHouseholdRepository : HouseholdRepository {
    val groups = MutableStateFlow<ReadState<Page<Group>>>(ReadState.Loading)
    val activeGroup = MutableStateFlow<ActiveGroup>(ActiveGroup.None)
    val selections = mutableListOf<GroupId>()
    var subscriptions = 0
    var selectCall: suspend (GroupId) -> Outcome<Unit> = { Outcome.Success(Unit) }

    override fun observeAllGroups(): Flow<ReadState<Page<Group>>> =
        flow {
            subscriptions++
            emitAll(groups)
        }

    override fun observeGroups(page: PageRequest): Flow<ReadState<Page<Group>>> = error("Unexpected call")

    override fun observeActiveGroup(): Flow<ActiveGroup> = activeGroup

    override suspend fun selectGroup(groupId: GroupId): Outcome<Unit> {
        selections += groupId
        return selectCall(groupId).also { if (it is Outcome.Success) activeGroup.value = ActiveGroup.Selected(groupId) }
    }

    override fun observeGroup(groupId: GroupId): Flow<ReadState<GroupDetails>> = error("Unexpected call")

    override fun observeMembers(
        groupId: GroupId,
        state: MembershipState,
        page: PageRequest,
    ): Flow<ReadState<Page<Membership>>> = error("Unexpected call")

    override fun observeExitConditions(groupId: GroupId): Flow<ReadState<ExitConditions>> = error("Unexpected call")

    override suspend fun create(
        name: String,
        context: CommandContext,
    ): Outcome<Group> = error("Unexpected call")

    override suspend fun join(
        code: InvitationCode,
        context: CommandContext,
    ): Outcome<Membership> = error("Unexpected call")

    override suspend fun rotateInvitation(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<InvitationCode> = error("Unexpected call")

    override suspend fun transferAdmin(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Group> = error("Unexpected call")

    override suspend fun leave(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> = error("Unexpected call")

    override suspend fun exclude(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Unit> = error("Unexpected call")

    override suspend fun delete(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> = error("Unexpected call")
}
