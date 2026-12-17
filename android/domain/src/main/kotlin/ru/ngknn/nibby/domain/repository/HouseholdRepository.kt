package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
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

/**
 * Членство в группах и локальный выбор текущего аккаунта
 *
 * Подтвержденная потеря доступа сбрасывает выбор группы и закрывает ее снимки
 */
interface HouseholdRepository {
    /** Наблюдает целый снимок групп текущего аккаунта */
    fun observeAllGroups(): Flow<ReadState<Page<Group>>>

    /** Наблюдает одну страницу доступных групп */
    fun observeGroups(page: PageRequest): Flow<ReadState<Page<Group>>>

    /** Наблюдает доступный локальный выбор группы */
    fun observeActiveGroup(): Flow<ActiveGroup>

    /** Сохраняет выбор группы при подтвержденном членстве текущего аккаунта */
    suspend fun selectGroup(groupId: GroupId): Outcome<Unit>

    /** Наблюдает сводку группы с кодом только в актуальном снимке администратора */
    fun observeGroup(groupId: GroupId): Flow<ReadState<GroupDetails>>

    /** Наблюдает страницу членств заданного статуса */
    fun observeMembers(
        groupId: GroupId,
        state: MembershipState,
        page: PageRequest,
    ): Flow<ReadState<Page<Membership>>>

    /** Читает условия выхода текущего участника с сервера */
    fun observeExitConditions(groupId: GroupId): Flow<ReadState<ExitConditions>>

    /** Создает группу и возвращает ее из ответа сервера */
    suspend fun create(
        name: String,
        context: CommandContext,
    ): Outcome<Group>

    /** Подтверждает вступление по коду приглашения */
    suspend fun join(
        code: InvitationCode,
        context: CommandContext,
    ): Outcome<Membership>

    /** Обновляет приглашение после проверки роли сервером */
    suspend fun rotateInvitation(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<InvitationCode>

    /** Передает роль и возвращает новую сводку текущего участника */
    suspend fun transferAdmin(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Group>

    /** Запрашивает выход текущего участника */
    suspend fun leave(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit>

    /** Запрашивает исключение указанного участника */
    suspend fun exclude(
        groupId: GroupId,
        target: UserId,
        context: CommandContext,
    ): Outcome<Unit>

    /** Запрашивает удаление группы */
    suspend fun delete(
        groupId: GroupId,
        context: CommandContext,
    ): Outcome<Unit>
}
