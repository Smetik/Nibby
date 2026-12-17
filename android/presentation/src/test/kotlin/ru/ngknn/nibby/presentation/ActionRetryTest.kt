package ru.ngknn.nibby.presentation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Freshness
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadSnapshot
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.StaleReason
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.usecase.auth.ObserveSessionUseCase
import ru.ngknn.nibby.presentation.flow.ActionState
import ru.ngknn.nibby.presentation.flow.ActionViewModel
import ru.ngknn.nibby.presentation.flow.UiText
import ru.ngknn.nibby.presentation.flow.confirmedByServer
import java.time.Instant
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ActionRetryTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun freezesIntentAndKeyUntilExplicitRetry() =
        runTest {
            val result = CompletableDeferred<Outcome<Unit>>()
            val model = CommandProbe(auth()) { if (it == 1) result.await() else Outcome.Success(Unit) }
            try {
                runCurrent()
                model.send(100)
                assertEquals(ActionState.Sending(UiText(R.string.history_quantity, 100)), model.actionState.value)
                assertFalse(model.canEdit)
                model.send(200)
                model.validationError()
                model.retryCommand()
                runCurrent()
                result.complete(Outcome.Indeterminate(DomainError.Timeout))
                runCurrent()
                assertEquals(ActionState.Uncertain(UiText(R.string.history_quantity, 100), DomainError.Timeout), model.actionState.value)

                model.send(300)
                model.validationError()
                model.clearResult()
                model.unkeyed()
                runCurrent()
                assertEquals(1, model.requests.size)
                assertEquals(0, model.unkeyedRequests)
                model.retryCommand()
                model.retryCommand()
                runCurrent()
                assertEquals(2, model.requests.size)
                assertEquals(model.requests.first(), model.requests.last())
                assertEquals(ActionState.Done, model.actionState.value)
                assertTrue(model.consumeCompletion())
                assertFalse(model.consumeCompletion())
                assertEquals(ActionState.Idle, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun clearsUnconsumedResultWhenAnotherAccountSignsIn() =
        runTest {
            val auth = auth()
            val model = CommandProbe(auth) { Outcome.Success(Unit) }
            try {
                runCurrent()
                model.send(100)
                runCurrent()
                assertEquals(ActionState.Done, model.actionState.value)
                auth.session.value = SessionState.SignedIn(account.copy(id = UserId(UUID(0, 5))), SessionVerification.Verified)
                runCurrent()
                assertEquals(ActionState.Idle, model.actionState.value)
                assertFalse(model.consumeCompletion())
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun leavingAndReturningToAccountCannotRecoverOriginalKey() =
        runTest {
            val auth = auth()
            val model = CommandProbe(auth) { Outcome.Indeterminate(DomainError.Timeout) }
            try {
                runCurrent()
                model.send(100)
                runCurrent()
                auth.session.value = SessionState.SignedIn(account.copy(id = UserId(UUID(0, 5))), SessionVerification.Verified)
                runCurrent()
                auth.session.value = SessionState.SignedIn(account, SessionVerification.Verified)
                runCurrent()
                model.retryCommand()
                runCurrent()
                assertEquals(1, model.requests.size)
                assertTrue(model.actionState.value is ActionState.RecoveryRequired)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun restoredScreenRequiresFreshServerDataAndNewSubmission() =
        runTest {
            val auth = auth()
            val saved = SavedStateHandle()
            val previous = CommandProbe(auth, saved) { Outcome.Indeterminate(DomainError.Timeout) }
            runCurrent()
            previous.send(100)
            runCurrent()
            val original = previous.requests.single().second
            previous.viewModelScope.cancel()
            val values = saved.keys().associateWith { saved.get<Any>(it) }
            assertEquals(listOf(true), values.values.toList())

            val restored = CommandProbe(auth, SavedStateHandle(values))
            try {
                runCurrent()
                assertTrue(restored.actionState.value is ActionState.RecoveryRequired)
                restored.retryCommand()
                restored.send(100)
                val cache = ReadSnapshot(Unit, Instant.EPOCH, isPersisted = true)
                restored.reviewState { flowOf(ReadState.Data(cache, Freshness.STALE, StaleReason.OFFLINE)).confirmedByServer() }
                runCurrent()
                assertTrue((restored.actionState.value as ActionState.RecoveryRequired).refreshFailed)
                assertFalse(restored.canEdit)
                assertTrue(restored.requests.isEmpty())

                val fresh = ReadSnapshot(Unit, Instant.EPOCH.plusSeconds(1))
                restored.reviewState {
                    flowOf(
                        ReadState.Data(cache, Freshness.STALE, StaleReason.CHECKING),
                        ReadState.Data(fresh, Freshness.CURRENT),
                    ).confirmedByServer()
                }
                restored.send(100)
                runCurrent()
                assertTrue(restored.requests.isEmpty())
                assertEquals(ActionState.Reviewed, restored.actionState.value)
                restored.send(100)
                runCurrent()
                assertNotEquals(original, restored.requests.single().second)
            } finally {
                restored.viewModelScope.cancel()
            }
        }

    @Test
    fun reviewDiscardsRetryAndDoesNotReplayUnkeyedRequest() =
        runTest {
            val model = CommandProbe(auth()) { Outcome.Indeterminate(DomainError.Timeout) }
            try {
                runCurrent()
                model.send(100)
                runCurrent()
                model.reviewState { false }
                model.retryCommand()
                runCurrent()
                assertEquals(1, model.requests.size)
                assertTrue(model.actionState.value is ActionState.RecoveryRequired)
                model.reviewState { true }
                runCurrent()

                model.unkeyed()
                runCurrent()
                model.retryCommand()
                model.unkeyed()
                assertEquals(1, model.unkeyedRequests)
                assertTrue(model.actionState.value is ActionState.RecoveryRequired)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun retryRetainsKeyWhenOfflineAndRequiresReadAfterKeyConflict() =
        runTest {
            val model =
                CommandProbe(auth()) {
                    when (it) {
                        1 -> Outcome.Indeterminate(DomainError.Timeout)
                        2 -> Outcome.Failure(DomainError.Offline)
                        else -> Outcome.Failure(DomainError.CommandKeyConflict())
                    }
                }
            try {
                runCurrent()
                model.send(100)
                runCurrent()
                model.retryCommand()
                runCurrent()
                assertEquals(ActionState.Uncertain(UiText(R.string.history_quantity, 100), DomainError.Offline), model.actionState.value)
                model.retryCommand()
                runCurrent()
                assertEquals(1, model.requests.distinct().size)
                assertFalse(model.canEdit)
                assertTrue(model.actionState.value is ActionState.RecoveryRequired)
                model.retryCommand()
                runCurrent()
                assertEquals(3, model.requests.size)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    private fun auth() = FakeAuthRepository().apply { session.value = SessionState.SignedIn(account, SessionVerification.Verified) }

    private class CommandProbe(
        auth: FakeAuthRepository,
        saved: SavedStateHandle = SavedStateHandle(),
        private val reply: suspend (Int) -> Outcome<Unit> = { Outcome.Success(Unit) },
    ) : ActionViewModel(ObserveSessionUseCase(auth), saved) {
        val requests = mutableListOf<Pair<Int, CommandContext>>()
        var unkeyedRequests = 0

        fun send(amount: Int) =
            command(UiText(R.string.history_quantity, amount)) {
                requests.add(amount to it)
                reply(requests.size)
            }

        fun validationError() = fail(DomainError.Protocol())

        fun unkeyed() =
            authenticate(UiText(R.string.account_send_link)) {
                unkeyedRequests += 1
                Outcome.Indeterminate(DomainError.Timeout)
            }
    }
}
