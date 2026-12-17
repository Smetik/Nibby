package ru.ngknn.nibby.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.model.catalog.CatalogSource
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.group.MembershipState
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.usecase.auth.LogoutUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.auth.RegisterUserUseCase
import ru.ngknn.nibby.domain.usecase.auth.RequestPasswordResetUseCase
import ru.ngknn.nibby.domain.usecase.auth.ResetPasswordUseCase
import ru.ngknn.nibby.domain.usecase.catalog.LookupProductUseCase
import ru.ngknn.nibby.domain.usecase.catalog.ScanBarcodeUseCase
import ru.ngknn.nibby.domain.usecase.group.CreateHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.JoinHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import ru.ngknn.nibby.presentation.auth.AccountViewModel
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.group.GroupEntryViewModel
import ru.ngknn.nibby.presentation.stock.BarcodeViewModel
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class EntryViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun accountFormsCheckConfirmationAndUseNormalizedInput() =
        runTest {
            val auth = FakeAuthRepository()
            val actions = mutableListOf<String>()
            val repository =
                object : AuthRepository by auth {
                    override suspend fun register(input: RegisterInput) =
                        Outcome.Success(account).also {
                            actions.add("register ${input.email} ${input.displayName}")
                        }

                    override suspend fun requestPasswordReset(email: String) = Outcome.Success(Unit).also { actions.add("request $email") }

                    override suspend fun resetPassword(input: ResetPasswordInput) =
                        Outcome.Success(Unit).also { actions.add("reset ${input.token}") }

                    override suspend fun logout() = Outcome.Success(LogoutOutcome.ServerClosed).also { actions.add("logout") }
                }
            val model =
                AccountViewModel(
                    SavedStateHandle(),
                    ObserveSessionUseCase(repository),
                    RegisterUserUseCase(repository),
                    RequestPasswordResetUseCase(repository),
                    ResetPasswordUseCase(repository),
                    LogoutUserUseCase(repository),
                )
            try {
                val password = "Local-Test-Password"
                val email = " ${account.email.uppercase()} "
                val token = "t".repeat(32)
                model.register(email, " Nibby ", password, "different")
                runCurrent()
                assertTrue((model.actionState.value as ActionState.Failed).error is DomainError.Validation)
                assertTrue(actions.isEmpty())

                model.register(email, " Nibby ", password, password)
                runCurrent()
                model.request(email)
                runCurrent()
                model.reset(token, password, "different")
                runCurrent()
                assertEquals(2, actions.size)
                model.reset(" $token ", password, password)
                runCurrent()
                model.logout()
                runCurrent()

                assertEquals(listOf("register ${account.email} Nibby", "request ${account.email}", "reset $token", "logout"), actions)
                assertEquals(ActionState.Done, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun createAndJoinSelectOnlyGroupConfirmedByRepository() =
        runTest {
            val auth = FakeAuthRepository()
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            val groups = FakeHouseholdRepository()
            val repository =
                object : HouseholdRepository by groups {
                    override suspend fun create(
                        name: String,
                        context: CommandContext,
                    ) = Outcome.Success(firstGroup).also {
                        assertEquals("Home", name)
                        assertEquals(account.id, context.accountId)
                    }

                    override suspend fun join(
                        code: InvitationCode,
                        context: CommandContext,
                    ) = Outcome
                        .Success(
                            Membership.create(
                                MembershipId(UUID(0, 7)),
                                secondGroup.id,
                                account.id,
                                account.displayName,
                                GroupRole.MEMBER,
                                MembershipState.ACTIVE,
                                Instant.EPOCH,
                                null,
                            ),
                        ).also { assertEquals("ABCD-1234", code.value) }
                }
            val model =
                GroupEntryViewModel(
                    SavedStateHandle(),
                    ObserveSessionUseCase(auth),
                    GetGroupsUseCase(repository),
                    CreateHouseholdUseCase(repository),
                    JoinHouseholdUseCase(repository),
                    SwitchHouseholdUseCase(repository),
                )
            try {
                runCurrent()
                model.submit("  ", creating = true)
                runCurrent()
                assertTrue(groups.selections.isEmpty())
                model.submit(" Home ", creating = true)
                runCurrent()
                model.submit(" ABCD-1234 ", creating = false)
                runCurrent()
                assertEquals(listOf(firstGroup.id, secondGroup.id), groups.selections)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun catalogUsesValidatedBarcodeAndCanClearResult() =
        runTest {
            val calls = mutableListOf<Barcode>()
            val catalog =
                object : ProductCatalogRepository {
                    override suspend fun lookup(barcode: Barcode): Outcome<CatalogProduct> {
                        calls += barcode
                        return Outcome.Success(CatalogProduct(barcode, "Молоко", CatalogSource.OPEN_FOOD_FACTS, Instant.EPOCH))
                    }
                }
            val scanner = FakeCameraScanner(flowOf(Outcome.Success("bad"), Outcome.Success("12345678")))
            val model = BarcodeViewModel(LookupProductUseCase(catalog), ScanBarcodeUseCase(scanner))
            assertEquals(Outcome.Success(Barcode("12345678")), model.scan().first())
            try {
                model.search("x")
                runCurrent()
                assertTrue(calls.isEmpty())
                assertTrue(model.state.value.result is Outcome.Failure)
                model.search("00123456")
                model.search("00123457")
                runCurrent()
                assertEquals(listOf(Barcode("00123456")), calls)
                assertTrue(model.state.value.result is Outcome.Success)
                model.clear()
                assertNull(model.state.value.result)
            } finally {
                model.viewModelScope.cancel()
            }
        }
}
