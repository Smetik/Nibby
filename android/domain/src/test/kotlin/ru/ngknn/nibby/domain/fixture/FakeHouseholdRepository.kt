package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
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

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeHouseholdRepository : HouseholdRepository {
    val calls = Calls()
    var groupsFlow: Flow<ReadState<Page<Group>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    val activeGroup: MutableStateFlow<ActiveGroup> = MutableStateFlow(ActiveGroup.None)
    var selectGroupResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)
    var groupFlow: Flow<ReadState<GroupDetails>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var membersFlow: Flow<ReadState<Page<Membership>>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var exitConditionsFlow: Flow<ReadState<ExitConditions>> = flowOf(ReadState.Unavailable(DomainError.Offline))
    var createResult: Outcome<Group> = Outcome.Failure(DomainError.Offline)
    var joinResult: Outcome<Membership> = Outcome.Failure(DomainError.Offline)
    var rotateInvitationResult: Outcome<InvitationCode> = Outcome.Failure(DomainError.Offline)
    var transferAdminResult: Outcome<Group> = Outcome.Failure(DomainError.Offline)
    var leaveResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)
    var excludeResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)
    var deleteResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)

    override fun observeAllGroups(): Flow<ReadState<Page<Group>>> = groupsFlow

    override fun observeGroups(page: PageRequest): Flow<ReadState<Page<Group>>> {
        calls.record("observeGroups", page)
        return groupsFlow
    }

    override fun observeActiveGroup(): Flow<ActiveGroup> {
        calls.record("observeActiveGroup")
        return activeGroup
    }

    override suspend fun selectGroup(groupId: GroupId): Outcome<Unit> {
        calls.record("selectGroup", groupId)
        if (selectGroupResult is Outcome.Success) activeGroup.value = ActiveGroup.Selected(groupId)
        return selectGroupResult
    }

    override fun observeGroup(groupId: GroupId): Flow<ReadState<GroupDetails>> {
        calls.record("observeGroup", groupId)
        return groupFlow
    }

    override fun observeMembers(
        groupId: GroupId,
        state: MembershipState,
        page: PageRequest,
    ): Flow<ReadState<Page<Membership>>> {
        calls.record("observeMembers", groupId, state, page)
        return membersFlow
    }

    override fun observeExitConditions(groupId: GroupId): Flow<ReadState<ExitConditions>> {
        calls.record("observeExitConditions", groupId)
        return exitConditionsFlow
    }

    override suspend fun create(
        name: String,
        context: CommandContext,
    ): Outcome<Group> {
        calls.record("create", name, context)
        return createResult
    }

    override suspend fun join(
        code: InvitationCode,
        context: CommandContext,
    ): Outcome<Membership> {
        calls.record("join", code, context)
        return joinResult
    }

    override suspend fun rotateInvitation(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<InvitationCode> {
        calls.record("rotateInvitation", groupId, context)
        return rotateInvitationResult
    }

    override suspend fun transferAdmin(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Group> {
        calls.record("transferAdmin", groupId, target, context)
        return transferAdminResult
    }

    override suspend fun leave(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> {
        calls.record("leave", groupId, context)
        return leaveResult
    }

    override suspend fun exclude(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Unit> {
        calls.record("exclude", groupId, target, context)
        return excludeResult
    }

    override suspend fun delete(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit> {
        calls.record("delete", groupId, context)
        return deleteResult
    }
}
