package ru.ngknn.nibby.domain.usecase

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.FakeHouseholdRepository
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.adminGroup
import ru.ngknn.nibby.domain.fixture.anotherGroupId
import ru.ngknn.nibby.domain.fixture.assertValidation
import ru.ngknn.nibby.domain.fixture.balance
import ru.ngknn.nibby.domain.fixture.buyerContext
import ru.ngknn.nibby.domain.fixture.call
import ru.ngknn.nibby.domain.fixture.current
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.invite
import ru.ngknn.nibby.domain.fixture.later
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.member
import ru.ngknn.nibby.domain.fixture.memberGroup
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.one
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.pageRequest
import ru.ngknn.nibby.domain.fixture.periodId
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.RemoteProblem
import ru.ngknn.nibby.domain.model.RuleViolationReason
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.InventoryBlocker
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import ru.ngknn.nibby.domain.usecase.group.CreateHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.DeleteHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.ExcludeMemberUseCase
import ru.ngknn.nibby.domain.usecase.group.GetExitConditionsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.group.JoinHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.LeaveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.ObserveActiveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.RefreshInvitationCodeUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.TransferAdminUseCase

/** Проверяет выбор группы, наблюдение за членством и команды администратора */
class HouseholdUseCasesTest {
    private val repository = FakeHouseholdRepository()

    /** Пустая страница подтверждена отдельно от ошибки чтения без кеша */
    @Test
    fun distinguishesEmptyGroupsFromUnavailable() =
        runTest {
            val empty = current(page(emptyList<Group>()))
            val unavailable = ReadState.Unavailable(DomainError.Offline)
            val getGroups = GetGroupsUseCase(repository)
            repository.groupsFlow = flowOf(ReadState.Loading, empty)
            assertEquals(listOf(ReadState.Loading, empty), getGroups(pageRequest).toList())
            assertEquals(listOf(ReadState.Loading, empty), getGroups.all().toList())
            repository.groupsFlow = flowOf(ReadState.Loading, unavailable)
            assertEquals(listOf(ReadState.Loading, unavailable), getGroups().toList())
            val invalid = getGroups(PageRequest(101, -1)).first() as ReadState.Unavailable
            assertValidation(invalid.error, "limit", "offset")
            assertEquals(listOf(call("observeGroups", pageRequest), call("observeGroups", PageRequest())), repository.calls.all)
        }

    /** Поток выбора группы передает переключение и сброс */
    @Test
    fun observesSwitchAndClearedSelection() =
        runTest {
            val states = mutableListOf<ActiveGroup>()
            val watch =
                backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
                    ObserveActiveHouseholdUseCase(repository)().collect { states += it }
                }
            val selections = listOf(ActiveGroup.Selected(groupId), ActiveGroup.Selected(anotherGroupId), ActiveGroup.None)
            for (state in selections) {
                repository.activeGroup.value = state
                testScheduler.runCurrent()
            }
            assertEquals(listOf(ActiveGroup.None) + selections, states)
            assertEquals(call("observeActiveGroup"), repository.calls.all.single())
            watch.cancel()
        }

    /** Неудачный выбор сохраняет прежнюю группу */
    @Test
    fun switchesOnlyAfterSuccessfulLocalSelection() =
        runTest {
            val switch = SwitchHouseholdUseCase(repository)
            repository.activeGroup.value = ActiveGroup.Selected(groupId)
            repository.selectGroupResult = Outcome.Failure(DomainError.NotFound())
            assertSame(repository.selectGroupResult, switch(anotherGroupId))
            assertEquals(ActiveGroup.Selected(groupId), repository.activeGroup.value)

            repository.selectGroupResult = Outcome.Success(Unit)
            assertEquals(Outcome.Success(Unit), switch(anotherGroupId))
            assertEquals(ActiveGroup.Selected(anotherGroupId), repository.activeGroup.value)
            assertEquals(List(2) { call("selectGroup", anotherGroupId) }, repository.calls.all)
        }

    /** Создание группы проверяет имя и возвращает подтвержденную роль */
    @Test
    fun createsGroupWithServerRole() =
        runTest {
            val create = CreateHouseholdUseCase(repository)
            repository.createResult = Outcome.Success(adminGroup)
            assertSame(repository.createResult, create(" Квартира ", buyerContext))
            assertValidation(create("   ", buyerContext), "name")
            assertEquals(call("create", "Квартира", buyerContext), repository.calls.all.single())
        }

    /** Вступление сохраняет регистр кода и различает ошибки кода и неизвестный исход */
    @Test
    fun joinsWithCaseSensitiveCodeAndExactCommandContext() =
        runTest {
            val join = JoinHouseholdUseCase(repository)
            val missing = Outcome.Failure(DomainError.InvalidInvitation())
            val unknown = Outcome.Indeterminate(DomainError.CommandInProgress(RemoteProblem("IDEMPOTENCY_IN_PROGRESS")))
            for (result in listOf(unknown, Outcome.Success(member), missing)) {
                repository.joinResult = result
                assertSame(result, join(" ${invite.value} ", buyerContext))
            }
            assertValidation(join("short", buyerContext), "code")
            assertEquals(List(3) { call("join", invite, buyerContext) }, repository.calls.all)
        }

    /** Сводка сообщает код только в актуальном снимке администратора */
    @Test
    fun observesGroupDetailsWithRoleSpecificInvitation() =
        runTest {
            val getHousehold = GetHouseholdUseCase(repository)
            val currentAdmin = current(GroupDetails.create(adminGroup, invite))
            val currentMember = current(GroupDetails.create(memberGroup))
            val cachedAdmin =
                ReadState.Data(
                    ReadSnapshot(GroupDetails.create(adminGroup), now, isPersisted = true),
                    Freshness.STALE,
                    StaleReason.CHECKING,
                )
            repository.groupFlow = flowOf(cachedAdmin, currentAdmin, currentMember)
            assertEquals(listOf(cachedAdmin, currentAdmin, currentMember), getHousehold(groupId).toList())
            assertEquals(call("observeGroup", groupId), repository.calls.all.single())
        }

    /** Список различает периоды членства и передает номер страницы */
    @Test
    fun requestsActiveAndHistoricalMemberships() =
        runTest {
            val getMembers = GetMembersUseCase(repository)
            val historical =
                Membership.create(
                    MembershipId(id(19)),
                    groupId,
                    actor,
                    "Саша",
                    GroupRole.MEMBER,
                    MembershipState.LEFT,
                    now,
                    later,
                )
            val members = page(listOf(historical), 6)
            repository.membersFlow = reading(members)
            assertEquals(current(members), getMembers(groupId, MembershipState.LEFT, pageRequest).first())
            val active = page(listOf(member))
            repository.membersFlow = reading(active)
            assertEquals(current(active), getMembers(groupId).first())
            assertEquals(
                listOf(
                    call("observeMembers", groupId, MembershipState.LEFT, pageRequest),
                    call("observeMembers", groupId, MembershipState.ACTIVE, PageRequest()),
                ),
                repository.calls.all,
            )
        }

    /** Смена кода сохраняет серверный отказ в доступе */
    @Test
    fun refreshesInvitationWithServerAuthority() =
        runTest {
            val refresh = RefreshInvitationCodeUseCase(repository)
            val denied = Outcome.Failure(DomainError.Forbidden())
            for (result in listOf(Outcome.Success(invite), denied)) {
                repository.rotateInvitationResult = result
                assertSame(result, refresh(groupId, buyerContext))
            }
            assertEquals(List(2) { call("rotateInvitation", groupId, buyerContext) }, repository.calls.all)
        }

    /** Передача админства сохраняет целевого участника и роль из ответа */
    @Test
    fun transfersAdminWithExplicitTarget() =
        runTest {
            repository.transferAdminResult = Outcome.Success(memberGroup)
            assertSame(repository.transferAdminResult, TransferAdminUseCase(repository)(groupId, other, buyerContext))
            assertEquals(call("transferAdmin", groupId, other, buyerContext), repository.calls.all.single())
        }

    /** Условия выхода передают блокировки и допускают незавершенные запросы */
    @Test
    fun observesAuthoritativeExitConditions() =
        runTest {
            val getConditions = GetExitConditionsUseCase(repository)
            val blocker = InventoryBlocker(lotId, periodId, OwnerKind.USER, actor, one)
            val blocked = ExitConditions.create(false, listOf(balance()), listOf(blocker), true, 1)
            val ready = ExitConditions.create(true, emptyList(), emptyList(), false, 1)
            repository.exitConditionsFlow = flowOf(current(blocked), current(ready))
            assertEquals(listOf(current(blocked), current(ready)), getConditions(groupId).toList())
            assertEquals(call("observeExitConditions", groupId), repository.calls.all.single())
        }

    /** Выход передает подтверждение и отказ из-за долга */
    @Test
    fun leavesHouseholdOnlyOnServerSuccess() =
        runTest {
            val leave = LeaveHouseholdUseCase(repository)
            for (result in listOf(
                Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.DEBTS_NOT_SETTLED)),
                Outcome.Success(Unit),
            )) {
                repository.leaveResult = result
                assertSame(result, leave(groupId, buyerContext))
            }
            assertEquals(List(2) { call("leave", groupId, buyerContext) }, repository.calls.all)
        }

    /** Исключение передает одну команду и сохраняет отказ */
    @Test
    fun excludesMemberWithoutExtraCommands() =
        runTest {
            val exclude = ExcludeMemberUseCase(repository)
            val denied = Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.DEBTS_NOT_SETTLED))
            repository.excludeResult = denied
            assertSame(denied, exclude(groupId, other, buyerContext))
            repository.excludeResult = Outcome.Success(Unit)
            assertEquals(Outcome.Success(Unit), exclude(groupId, other, buyerContext))
            assertEquals(List(2) { call("exclude", groupId, other, buyerContext) }, repository.calls.all)
        }

    /** Удаление группы сохраняет серверную блокировку по остатку */
    @Test
    fun deletesHouseholdOnlyOnServerSuccess() =
        runTest {
            val delete = DeleteHouseholdUseCase(repository)
            val denied = Outcome.Failure(DomainError.RuleViolation(RuleViolationReason.STOCK_NOT_RESOLVED))
            for (result in listOf(denied, Outcome.Success(Unit))) {
                repository.deleteResult = result
                assertSame(result, delete(groupId, buyerContext))
            }
            assertEquals(List(2) { call("delete", groupId, buyerContext) }, repository.calls.all)
        }
}
