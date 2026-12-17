package ru.ngknn.nibby.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.GetMembersUseCase
import ru.ngknn.nibby.domain.usecase.stock.AddPurchaseUseCase
import ru.ngknn.nibby.domain.usecase.stock.GetInventoryUseCase
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.navigation.AddPurchase
import ru.ngknn.nibby.presentation.stock.NewPurchaseViewModel
import java.time.Instant
import java.util.UUID

/** Проверяет черновик покупки и безопасный повтор после потери ответа */
@OptIn(ExperimentalCoroutinesApi::class)
class NewPurchaseViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun keepsValidDraftAndOriginalRequestAfterTimeout() =
        runTest {
            val auth = FakeAuthRepository().apply { session.value = SessionState.SignedIn(account, SessionVerification.Verified) }
            val member =
                Membership.create(
                    MembershipId(UUID(0, 7)),
                    firstGroup.id,
                    account.id,
                    account.displayName,
                    GroupRole.ADMIN,
                    MembershipState.ACTIVE,
                    Instant.EPOCH,
                    null,
                )
            val household =
                object : HouseholdRepository by FakeHouseholdRepository() {
                    override fun observeMembers(
                        groupId: GroupId,
                        state: MembershipState,
                        page: PageRequest,
                    ) = flowOf(snapshot(listOf(member)))
                }
            val purchases = PurchaseRecorder()
            val model =
                NewPurchaseViewModel(
                    AddPurchase(firstGroup.id.value.toString()),
                    SavedStateHandle(),
                    ObserveSessionUseCase(auth),
                    GetMembersUseCase(household),
                    GetInventoryUseCase(FakeInventoryRepository()),
                    AddPurchaseUseCase(purchases),
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.members.collect() }
            try {
                runCurrent()
                model.save()
                assertTrue("name" in model.errors.value)
                assertTrue(purchases.requests.isEmpty())

                model.edit {
                    it.copy(name = " Молоко ", unit = ProductUnit.ML, quantity = "250", price = "10", mode = SplitMode.PERSONAL)
                }
                model.save()
                runCurrent()
                assertTrue(model.actionState.value is ActionState.Uncertain)
                model.edit { it.copy(quantity = "500") }
                assertEquals("250", model.draft.value.quantity)
                model.retryCommand()
                runCurrent()
                assertEquals(2, purchases.requests.size)
                assertEquals(purchases.requests.first(), purchases.requests.last())
                assertEquals(
                    "Молоко",
                    purchases.requests
                        .first()
                        .first.name,
                )
                assertEquals(ActionState.Done, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    private class PurchaseRecorder : PurchaseRepository {
        val requests = mutableListOf<Pair<NewPurchase, CommandContext>>()

        override suspend fun add(
            groupId: GroupId,
            input: NewPurchase,
            context: CommandContext,
        ): Outcome<PurchaseLot> {
            requests.add(input to context)
            return if (requests.size == 1) Outcome.Indeterminate(DomainError.Timeout) else Outcome.Success(lot(10))
        }

        override suspend fun update(
            groupId: GroupId,
            lotId: LotId,
            expectedVersion: ResourceVersion,
            change: PurchaseChange,
            context: CommandContext,
        ) = error("Unexpected update")

        override suspend fun delete(
            groupId: GroupId,
            lotId: LotId,
            expectedVersion: ResourceVersion,
            context: CommandContext,
        ) = error("Unexpected delete")
    }
}
