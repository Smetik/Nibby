package ru.ngknn.nibby.data.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.remote.api.GroupsApi
import ru.ngknn.nibby.data.remote.dto.AdminTransferDto
import ru.ngknn.nibby.data.remote.dto.GroupCreateDto
import ru.ngknn.nibby.data.remote.dto.JoinRequestDto
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import javax.inject.Inject

/** Читает членства и выполняет серверные команды группы */
internal class NetworkHouseholdRepository
    @Inject
    constructor(
        private val api: GroupsApi,
        private val data: RemoteData,
    ) : HouseholdRepository {
        override fun observeGroups(page: PageRequest): Flow<ReadState<Page<Group>>> =
            data.observe(
                ReadQuery(ReadArea.GROUP_LIST, "groups", page = page),
                asOf = Page<Group>::asOf,
                call = { api.groups(it, page.limit, page.offset) },
            ) { dto -> dto.toDomain(page) { it.toDomain() } }

        override fun observeActiveGroup() = data.activeGroup()

        override suspend fun selectGroup(groupId: GroupId) =
            data.select(groupId, { api.group(it, groupId.wire) }) { require(it.toDomain().group.id == groupId) }

        override fun observeGroup(groupId: GroupId) =
            data.observe(
                ReadQuery(ReadArea.GROUP, "group", groupId),
                groupAccess = true,
                lastValue = { value -> GroupDetails.create(value.group) },
                call = { api.group(it, groupId.wire) },
            ) { it.toDomain().also { details -> require(details.group.id == groupId) } }

        override fun observeMembers(
            groupId: GroupId,
            state: MembershipState,
            page: PageRequest,
        ): Flow<ReadState<Page<Membership>>> =
            data.observe(
                ReadQuery(ReadArea.GROUP, "members", groupId, listOf(state), page),
                groupAccess = true,
                asOf = Page<Membership>::asOf,
                call = { api.members(it, groupId.wire, page.limit, page.offset, state.name) },
            ) { dto -> dto.toDomain(page) { it.toDomain().also { member -> require(member.groupId == groupId && member.state == state) } } }

        override fun observeExitConditions(groupId: GroupId) =
            data.observe(
                ReadQuery(ReadArea.GROUP, "exit", groupId),
                groupAccess = true,
                call = { api.exitConditions(it, groupId.wire) },
            ) { it.toDomain() }

        override suspend fun create(
            name: String,
            context: CommandContext,
        ) = data.command(
            context,
            null,
            membershipChanges,
            setOf(201),
            grantsAccess = Group::id,
            call = { api.create(it, context.key, GroupCreateDto(name)) },
        ) { requireNotNull(it).toDomain() }

        override suspend fun join(
            code: InvitationCode,
            context: CommandContext,
        ) = data.command(
            context,
            null,
            membershipChanges,
            setOf(200, 201),
            grantsAccess = Membership::groupId,
            call = { api.join(it, context.key, JoinRequestDto(code.value)) },
        ) {
            requireNotNull(it).toDomain().also { member ->
                require(member.userId == context.accountId && member.state == MembershipState.ACTIVE)
            }
        }

        override suspend fun rotateInvitation(
            groupId: GroupId,
            context: CommandContext,
        ) = data.command(context, groupId, groupChanges, call = { api.rotateInvitation(it, groupId.wire, context.key) }) {
            InvitationCode(requireNotNull(it).code)
        }

        override suspend fun transferAdmin(
            groupId: GroupId,
            target: UserId,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            groupChanges + ReadArea.GROUP_LIST,
            call = { api.transferAdmin(it, groupId.wire, context.key, AdminTransferDto(target.wire)) },
        ) { requireNotNull(it).toDomain().also { group -> require(group.id == groupId) } }

        override suspend fun leave(
            groupId: GroupId,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            membershipChanges,
            setOf(204),
            losesAccess = true,
            call = { api.leave(it, groupId.wire, context.key) },
            map = {},
        )

        override suspend fun exclude(
            groupId: GroupId,
            target: UserId,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            membershipChanges,
            setOf(204),
            losesAccess = target == context.accountId,
            call = { api.exclude(it, groupId.wire, target.wire, context.key) },
            map = {},
        )

        override suspend fun delete(
            groupId: GroupId,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            membershipChanges,
            setOf(204),
            losesAccess = true,
            call = { api.delete(it, groupId.wire, context.key) },
            map = {},
        )

        private companion object {
            val groupChanges = setOf(ReadArea.GROUP, ReadArea.HISTORY)
            val membershipChanges = ReadArea.entries.toSet()
        }
    }

/** Строковый ключ исходного намерения */
internal val CommandContext.key: String get() = commandId.value.toString()

/** Идентификатор группы для параметров API */
internal val GroupId.wire: String get() = value.toString()

/** Идентификатор участника для параметров API */
internal val UserId.wire: String get() = value.toString()
