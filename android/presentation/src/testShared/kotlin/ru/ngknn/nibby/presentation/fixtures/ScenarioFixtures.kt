package ru.ngknn.nibby.presentation.fixtures

import androidx.lifecycle.SavedStateHandle
import ru.ngknn.nibby.domain.fixture.FakeAuthRepository
import ru.ngknn.nibby.domain.fixture.FakeBuyoutRepository
import ru.ngknn.nibby.domain.fixture.FakeConsumptionRepository
import ru.ngknn.nibby.domain.fixture.FakeHistoryRepository
import ru.ngknn.nibby.domain.fixture.FakeHouseholdRepository
import ru.ngknn.nibby.domain.fixture.FakeInventoryRepository
import ru.ngknn.nibby.domain.fixture.FakeLedgerRepository
import ru.ngknn.nibby.domain.fixture.FakePurchaseRepository
import ru.ngknn.nibby.domain.fixture.actor
import ru.ngknn.nibby.domain.fixture.adminGroup
import ru.ngknn.nibby.domain.fixture.balance
import ru.ngknn.nibby.domain.fixture.buyout
import ru.ngknn.nibby.domain.fixture.debtResult
import ru.ngknn.nibby.domain.fixture.groupId
import ru.ngknn.nibby.domain.fixture.id
import ru.ngknn.nibby.domain.fixture.invite
import ru.ngknn.nibby.domain.fixture.lotId
import ru.ngknn.nibby.domain.fixture.member
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.now
import ru.ngknn.nibby.domain.fixture.operation
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.profile
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.fixture.version
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.finance.DebtDetails
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryKind
import ru.ngknn.nibby.domain.model.history.HistoryResourceRef
import ru.ngknn.nibby.domain.usecase.auth.LogoutUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.auth.RegisterUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.RequestPasswordResetUseCase
import ru.ngknn.nibby.domain.usecase.auth.ResetPasswordUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ConfirmBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutRequestsUseCase
import ru.ngknn.nibby.domain.usecase.buyout.GetBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.MarkBuyoutPaidUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ProposeBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.buyout.RejectBuyoutPaymentUseCase
import ru.ngknn.nibby.domain.usecase.buyout.ResolveBuyoutUseCase
import ru.ngknn.nibby.domain.usecase.finance.ConfirmRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.ForgiveDebtUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestDetailsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtRequestsUseCase
import ru.ngknn.nibby.domain.usecase.finance.GetDebtsUseCase
import ru.ngknn.nibby.domain.usecase.finance.RecordRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RejectRepaymentUseCase
import ru.ngknn.nibby.domain.usecase.finance.RequestForgivenessUseCase
import ru.ngknn.nibby.domain.usecase.finance.ResolveForgivenessUseCase
import ru.ngknn.nibby.domain.usecase.group.CreateHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.DeleteHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.ExcludeMemberUseCase
import ru.ngknn.nibby.domain.usecase.group.GetExitConditionsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.GetHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.group.JoinHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.LeaveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.RefreshInvitationCodeUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.TransferAdminUseCase
import ru.ngknn.nibby.domain.usecase.history.GetHistoryUseCase
import ru.ngknn.nibby.domain.usecase.stock.AddPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.CancelConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.DeletePurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.DisposeRemainingUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.PreviewConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.RecordConsumptionUseCase
import ru.ngknn.nibby.domain.usecase.stock.UpdatePurchaseUseCase
import ru.ngknn.nibby.presentation.auth.AccountViewModel
import ru.ngknn.nibby.presentation.finance.FinanceViewModel
import ru.ngknn.nibby.presentation.group.GroupEntryViewModel
import ru.ngknn.nibby.presentation.group.GroupManageViewModel
import ru.ngknn.nibby.presentation.history.HistoryViewModel
import ru.ngknn.nibby.presentation.navigation.AddPurchase
import ru.ngknn.nibby.presentation.navigation.GroupGraph
import ru.ngknn.nibby.presentation.navigation.LotDetails
import ru.ngknn.nibby.presentation.stock.NewPurchaseViewModel
import ru.ngknn.nibby.presentation.stock.PurchaseDetailsViewModel
import ru.ngknn.nibby.domain.fixture.purchase as purchaseLot

/** Создает модели экранов с общими управляемыми источниками данных */
internal class ScenarioFixtures {
    val auth = FakeAuthRepository().apply { session.value = SessionState.SignedIn(profile, SessionVerification.Verified) }
    val groups = FakeHouseholdRepository()
    val inventory = FakeInventoryRepository()
    val purchases = FakePurchaseRepository()
    val history = FakeHistoryRepository()
    val consumption = FakeConsumptionRepository()
    val buyouts = FakeBuyoutRepository()
    val ledger = FakeLedgerRepository()

    val event =
        HistoryEvent.create(
            HistoryEventId(id(50)),
            actor,
            HistoryKind.CREATE_PURCHASE,
            1,
            HistoryResourceRef("PURCHASE", lotId.value),
            null,
            null,
            null,
            version,
            emptyList(),
            null,
            now,
            HistoryDetails.Purchase(purchaseLot(), null),
        )

    fun withData() = apply {
        groups.groupsFlow = reading(page(listOf(adminGroup)))
        groups.groupFlow = reading(GroupDetails.create(adminGroup, invite))
        val secondMember = Membership.create(MembershipId(id(51)), groupId, other, "Анна", GroupRole.MEMBER,
            MembershipState.ACTIVE, now, null)
        groups.membersFlow = reading(page(listOf(member, secondMember)))
        groups.exitConditionsFlow = reading(ExitConditions.create(true, emptyList(), emptyList(), false, 0))
        groups.createResult = Outcome.Success(adminGroup)
        groups.joinResult = Outcome.Success(member)
        groups.selectGroupResult = Outcome.Success(Unit)
        inventory.lotFlow = reading(purchaseLot())
        purchases.addResult = Outcome.Success(purchaseLot())
        auth.logoutResult = Outcome.Success(LogoutOutcome.ServerClosed)
        auth.registerResult = Outcome.Success(profile)
        auth.requestPasswordResetResult = Outcome.Success(Unit)
        auth.resetPasswordResult = Outcome.Success(Unit)
        history.historyFlow = reading(page(listOf(event)))
        ledger.debtsFlow = reading(page(listOf(balance())))
        ledger.debtDetailsFlow = reading(DebtDetails(balance(), page(emptyList())))
        ledger.requestsFlow = reading(page(listOf(operation())))
        ledger.requestFlow = reading(debtResult())
        buyouts.requestsFlow = reading(page(listOf(buyout())))
        buyouts.requestFlow = reading(buyout())
    }

    fun group() =
        GroupManageViewModel(
            GroupGraph(groupId.value.toString()),
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetHouseholdUseCase(groups),
            GetGroupsUseCase(groups),
            GetMembersUseCase(groups),
            GetExitConditionsUseCase(groups),
            RefreshInvitationCodeUseCase(groups),
            TransferAdminUseCase(groups),
            ExcludeMemberUseCase(groups),
            LeaveHouseholdUseCase(groups),
            DeleteHouseholdUseCase(groups),
            DisposeRemainingUseCase(inventory),
        )

    fun finance() =
        FinanceViewModel(
            GroupGraph(groupId.value.toString()),
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetDebtsUseCase(ledger),
            GetMembersUseCase(groups),
            GetDebtRequestsUseCase(ledger),
            GetBuyoutRequestsUseCase(buyouts),
            GetDebtDetailsUseCase(ledger),
            GetDebtRequestDetailsUseCase(ledger),
            GetBuyoutUseCase(buyouts),
            RecordRepaymentUseCase(ledger),
            RequestForgivenessUseCase(ledger),
            ForgiveDebtUseCase(ledger),
            ConfirmRepaymentUseCase(ledger),
            RejectRepaymentUseCase(ledger),
            ResolveForgivenessUseCase(ledger),
            ResolveBuyoutUseCase(buyouts),
            MarkBuyoutPaidUseCase(buyouts),
            ConfirmBuyoutUseCase(buyouts),
            RejectBuyoutPaymentUseCase(buyouts),
        )

    fun history() =
        HistoryViewModel(
            GroupGraph(groupId.value.toString()),
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetHistoryUseCase(history),
            GetMembersUseCase(groups),
            CancelConsumptionUseCase(consumption),
        )

    fun lot() =
        PurchaseDetailsViewModel(
            LotDetails(groupId.value.toString(), lotId.value.toString()),
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetPurchaseUseCase(inventory),
            GetMembersUseCase(groups),
            RecordConsumptionUseCase(consumption),
            PreviewConsumptionUseCase { _, _ -> Outcome.Failure(DomainError.Offline) },
            DisposeRemainingUseCase(inventory),
            UpdatePurchaseUseCase(purchases),
            DeletePurchaseUseCase(purchases),
            ProposeBuyoutUseCase(buyouts),
        )

    fun purchase() =
        NewPurchaseViewModel(
            AddPurchase(groupId.value.toString()),
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetMembersUseCase(groups),
            GetInventoryUseCase(inventory),
            AddPurchaseUseCase(purchases),
        )

    fun groupEntry() =
        GroupEntryViewModel(
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            GetGroupsUseCase(groups),
            CreateHouseholdUseCase(groups),
            JoinHouseholdUseCase(groups),
            SwitchHouseholdUseCase(groups),
        )

    fun account() =
        AccountViewModel(
            SavedStateHandle(),
            ObserveSessionUseCase(auth),
            RegisterUserUseCase(auth),
            RequestPasswordResetUseCase(auth),
            ResetPasswordUseCase(auth),
            LogoutUserUseCase(auth),
        )
}
