package ru.ngknn.nibby.presentation

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.auth.SignOutReason
import ru.ngknn.nibby.domain.model.group.ActiveGroup
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.domain.usecase.group.GetGroupsUseCase
import ru.ngknn.nibby.domain.usecase.group.ObserveActiveHouseholdUseCase
import ru.ngknn.nibby.domain.usecase.group.SwitchHouseholdUseCase
import ru.ngknn.nibby.presentation.launch.LaunchState
import ru.ngknn.nibby.presentation.launch.LaunchViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class LaunchViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val auth = FakeAuthRepository()
    private val groups = FakeHouseholdRepository()
    private val viewModel by lazy {
        LaunchViewModel(
            ObserveSessionUseCase(auth),
            GetGroupsUseCase(groups),
            ObserveActiveHouseholdUseCase(groups),
            SwitchHouseholdUseCase(groups),
        )
    }

    @After
    fun clear() = viewModel.viewModelScope.cancel()

    @Test
    fun restoresSelectionThenClosesProtectedBranchOnExpiredSession() =
        runTest {
            assertEquals(LaunchState.Checking, viewModel.state.value)
            runCurrent()
            auth.session.value = SessionState.SignedOut(SignOutReason.NO_SESSION)
            runCurrent()
            assertEquals(LaunchState.SignIn, viewModel.state.value)
            assertEquals(0, groups.subscriptions)

            groups.activeGroup.value = ActiveGroup.Selected(secondGroup.id)
            groups.groups.value = snapshot(listOf(firstGroup, secondGroup))
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            runCurrent()
            assertEquals(secondGroup, (viewModel.state.value as LaunchState.Groups).selected)

            auth.session.value = SessionState.SignedOut(SignOutReason.SESSION_EXPIRED)
            runCurrent()
            assertEquals(LaunchState.SignIn, viewModel.state.value)
        }

    @Test
    fun waitsForMembershipVerificationThenSelectsOnlyGroup() =
        runTest {
            val state = viewModel.state
            groups.groups.value = snapshot(listOf(firstGroup), StaleReason.CHECKING)
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            runCurrent()
            assertEquals(LaunchState.Checking, state.value)
            groups.groups.value = snapshot(listOf(firstGroup))
            runCurrent()
            assertEquals(firstGroup, (state.value as LaunchState.Groups).selected)
            assertEquals(listOf(firstGroup.id), groups.selections)
        }

    @Test
    fun selectsOnlyListedGroupAndRechecksAfterAccessLoss() =
        runTest {
            val state = viewModel.state
            groups.groups.value = snapshot(listOf(firstGroup, secondGroup))
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            runCurrent()
            assertNull((state.value as LaunchState.Groups).selected)

            viewModel.select(firstGroup.id)
            runCurrent()
            viewModel.select(firstGroup.id)
            assertEquals(listOf(firstGroup.id), groups.selections)

            viewModel.recheckAccess(firstGroup.id)
            assertEquals(LaunchState.Checking, state.value)
            runCurrent()
            assertEquals(secondGroup, (state.value as LaunchState.Groups).selected)
            assertEquals(2, groups.subscriptions)
        }

    @Test
    fun handlesOfflineUnknownEmptyAndPreviouslyConfirmedMemberships() =
        runTest {
            val state = viewModel.state
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Cached(DomainError.Offline))
            groups.groups.value = ReadState.Unavailable(DomainError.Offline)
            runCurrent()
            assertEquals(LaunchState.Retry(DomainError.Offline), state.value)
            groups.groups.value = snapshot(emptyList(), StaleReason.OFFLINE, DomainError.Offline)
            runCurrent()
            assertEquals(LaunchState.Retry(DomainError.Offline), state.value)
            viewModel.retry()
            groups.groups.value = snapshot(listOf(firstGroup), StaleReason.OFFLINE, DomainError.Offline)
            runCurrent()
            assertTrue((state.value as LaunchState.Groups).stale)
            assertEquals(firstGroup, (state.value as LaunchState.Groups).selected)
            groups.groups.value = snapshot(emptyList())
            runCurrent()
            assertTrue((state.value as LaunchState.Groups).groups.isEmpty())
        }

    @Test
    fun keepsOldGroupOpenUntilJoinedGroupAppearsInRoster() =
        runTest {
            val state = viewModel.state
            groups.activeGroup.value = ActiveGroup.Selected(firstGroup.id)
            groups.groups.value = snapshot(listOf(firstGroup))
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            runCurrent()
            assertEquals(firstGroup, (state.value as LaunchState.Groups).selected)

            groups.groups.value = snapshot(listOf(firstGroup), StaleReason.CHECKING)
            groups.activeGroup.value = ActiveGroup.Selected(secondGroup.id)
            viewModel.membershipChanged()
            runCurrent()
            assertEquals(firstGroup, (state.value as LaunchState.Groups).selected)

            groups.groups.value = snapshot(listOf(firstGroup, secondGroup))
            runCurrent()
            assertEquals(secondGroup, (state.value as LaunchState.Groups).selected)
            assertTrue(groups.selections.isEmpty())
        }

    @Test
    fun surfacesSelectionFailureAndAllowsUserToRetry() =
        runTest {
            val state = viewModel.state
            auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
            groups.groups.value = snapshot(listOf(firstGroup))
            groups.selectCall = { Outcome.Failure(DomainError.LocalStorage) }
            runCurrent()
            assertEquals(DomainError.LocalStorage, (state.value as LaunchState.Groups).selectionError)
            assertNull((state.value as LaunchState.Groups).selected)
            groups.selectCall = { Outcome.Success(Unit) }
            viewModel.select(firstGroup.id)
            runCurrent()
            assertEquals(firstGroup, (state.value as LaunchState.Groups).selected)
        }
}
