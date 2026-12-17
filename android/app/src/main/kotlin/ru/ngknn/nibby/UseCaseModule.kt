package ru.ngknn.nibby

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ViewModelComponent
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.repository.BarcodeScanner
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.repository.ConsumptionPreviewRepository
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.repository.HistoryRepository
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import ru.ngknn.nibby.domain.usecase.auth.LoginUserUseCase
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
import ru.ngknn.nibby.domain.usecase.catalog.LookupProductUseCase
import ru.ngknn.nibby.domain.usecase.catalog.ScanBarcodeUseCase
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
import ru.ngknn.nibby.domain.usecase.group.ObserveActiveHouseholdUseCase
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

/** Собирает доменные сценарии из привязок приложения */
@Module
@InstallIn(ViewModelComponent::class)
internal object UseCaseModule {
    @Provides
    fun observeSession(repository: AuthRepository) = ObserveSessionUseCase(repository)

    @Provides
    fun login(repository: AuthRepository) = LoginUserUseCase(repository)

    @Provides
    fun getGroups(repository: HouseholdRepository) = GetGroupsUseCase(repository)

    @Provides
    fun observeActiveGroup(repository: HouseholdRepository) = ObserveActiveHouseholdUseCase(repository)

    @Provides
    fun switchGroup(repository: HouseholdRepository) = SwitchHouseholdUseCase(repository)

    @Provides
    fun getInventory(repository: InventoryRepository) = GetInventoryUseCase(repository)

    @Provides
    fun logoutUser(repository: AuthRepository) = LogoutUserUseCase(repository)

    @Provides
    fun registerUser(repository: AuthRepository) = RegisterUserUseCase(repository)

    @Provides
    fun requestPasswordReset(repository: AuthRepository) = RequestPasswordResetUseCase(repository)

    @Provides
    fun resetPassword(repository: AuthRepository) = ResetPasswordUseCase(repository)

    @Provides
    fun confirmBuyout(repository: BuyoutRepository) = ConfirmBuyoutUseCase(repository)

    @Provides
    fun getBuyoutRequests(repository: BuyoutRepository) = GetBuyoutRequestsUseCase(repository)

    @Provides
    fun getBuyout(repository: BuyoutRepository) = GetBuyoutUseCase(repository)

    @Provides
    fun markBuyoutPaid(repository: BuyoutRepository) = MarkBuyoutPaidUseCase(repository)

    @Provides
    fun proposeBuyout(repository: BuyoutRepository) = ProposeBuyoutUseCase(repository)

    @Provides
    fun rejectBuyoutPayment(repository: BuyoutRepository) = RejectBuyoutPaymentUseCase(repository)

    @Provides
    fun resolveBuyout(repository: BuyoutRepository) = ResolveBuyoutUseCase(repository)

    @Provides
    fun lookupProduct(repository: ProductCatalogRepository) = LookupProductUseCase(repository)

    @Provides
    fun scanBarcode(repository: BarcodeScanner) = ScanBarcodeUseCase(repository)

    @Provides
    fun confirmRepayment(repository: LedgerRepository) = ConfirmRepaymentUseCase(repository)

    @Provides
    fun forgiveDebt(repository: LedgerRepository) = ForgiveDebtUseCase(repository)

    @Provides
    fun getDebtDetails(repository: LedgerRepository) = GetDebtDetailsUseCase(repository)

    @Provides
    fun getDebtRequestDetails(repository: LedgerRepository) = GetDebtRequestDetailsUseCase(repository)

    @Provides
    fun getDebtRequests(repository: LedgerRepository) = GetDebtRequestsUseCase(repository)

    @Provides
    fun getDebts(repository: LedgerRepository) = GetDebtsUseCase(repository)

    @Provides
    fun recordRepayment(repository: LedgerRepository) = RecordRepaymentUseCase(repository)

    @Provides
    fun rejectRepayment(repository: LedgerRepository) = RejectRepaymentUseCase(repository)

    @Provides
    fun requestForgiveness(repository: LedgerRepository) = RequestForgivenessUseCase(repository)

    @Provides
    fun resolveForgiveness(repository: LedgerRepository) = ResolveForgivenessUseCase(repository)

    @Provides
    fun createHousehold(repository: HouseholdRepository) = CreateHouseholdUseCase(repository)

    @Provides
    fun deleteHousehold(repository: HouseholdRepository) = DeleteHouseholdUseCase(repository)

    @Provides
    fun excludeMember(repository: HouseholdRepository) = ExcludeMemberUseCase(repository)

    @Provides
    fun getExitConditions(repository: HouseholdRepository) = GetExitConditionsUseCase(repository)

    @Provides
    fun getHousehold(repository: HouseholdRepository) = GetHouseholdUseCase(repository)

    @Provides
    fun getMembers(repository: HouseholdRepository) = GetMembersUseCase(repository)

    @Provides
    fun joinHousehold(repository: HouseholdRepository) = JoinHouseholdUseCase(repository)

    @Provides
    fun leaveHousehold(repository: HouseholdRepository) = LeaveHouseholdUseCase(repository)

    @Provides
    fun refreshInvitationCode(repository: HouseholdRepository) = RefreshInvitationCodeUseCase(repository)

    @Provides
    fun transferAdmin(repository: HouseholdRepository) = TransferAdminUseCase(repository)

    @Provides
    fun getHistory(repository: HistoryRepository) = GetHistoryUseCase(repository)

    @Provides
    fun addPurchase(repository: PurchaseRepository) = AddPurchaseUseCase(repository)

    @Provides
    fun cancelConsumption(repository: ConsumptionRepository) = CancelConsumptionUseCase(repository)

    @Provides
    fun deletePurchase(repository: PurchaseRepository) = DeletePurchaseUseCase(repository)

    @Provides
    fun disposeRemaining(repository: InventoryRepository) = DisposeRemainingUseCase(repository)

    @Provides
    fun getPurchase(repository: InventoryRepository) = GetPurchaseUseCase(repository)

    @Provides
    fun recordConsumption(repository: ConsumptionRepository) = RecordConsumptionUseCase(repository)

    @Provides
    fun previewConsumption(repository: ConsumptionPreviewRepository) = PreviewConsumptionUseCase(repository)

    @Provides
    fun updatePurchase(repository: PurchaseRepository) = UpdatePurchaseUseCase(repository)
}
