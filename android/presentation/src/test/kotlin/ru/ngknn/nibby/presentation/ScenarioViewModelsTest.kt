package ru.ngknn.nibby.presentation

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.ngknn.nibby.domain.fixture.balance
import ru.ngknn.nibby.domain.fixture.debtResult
import ru.ngknn.nibby.domain.fixture.invite
import ru.ngknn.nibby.domain.fixture.page
import ru.ngknn.nibby.domain.fixture.period
import ru.ngknn.nibby.domain.fixture.purchase
import ru.ngknn.nibby.domain.fixture.reading
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.finance.DebtIntent
import ru.ngknn.nibby.presentation.fixtures.ScenarioFixtures
import ru.ngknn.nibby.presentation.flow.ActionState

/** Проверяет реакции моделей экранов на данные и ошибки тестовых источников */
@OptIn(ExperimentalCoroutinesApi::class)
class ScenarioViewModelsTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun retriesRepaymentWithOriginalTermsAndContext() =
        runTest {
            val fixtures = ScenarioFixtures()
            fixtures.ledger.submitResult = Outcome.Indeterminate(DomainError.Timeout)
            val model = fixtures.finance()
            try {
                runCurrent()
                model.send(balance(), MoneyMinor(25), DebtIntent.RecordRepayment, "Саша")
                runCurrent()
                assertTrue(model.actionState.value is ActionState.Uncertain)
                fixtures.ledger.submitResult = Outcome.Success(debtResult())
                model.retryCommand()
                runCurrent()
                val commands =
                    fixtures.ledger.calls.all
                        .filter { it.method == "submit" }
                assertEquals(2, commands.size)
                assertEquals(commands.first(), commands.last())
                assertEquals(ActionState.Done, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun showsOfflineGroupCommandAndAllowsNewConfirmedAction() =
        runTest {
            val fixtures = ScenarioFixtures()
            val model = fixtures.group()
            try {
                runCurrent()
                model.rotate()
                runCurrent()
                assertEquals(ActionState.Failed(DomainError.Offline), model.actionState.value)
                fixtures.groups.rotateInvitationResult = Outcome.Success(invite)
                model.rotate()
                runCurrent()
                assertEquals(ActionState.Done, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun reloadsHistoryFromServerAfterOfflineResponse() =
        runTest {
            val fixtures = ScenarioFixtures()
            val model = fixtures.history()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.events.collect() }
            try {
                runCurrent()
                assertEquals(ReadState.Unavailable(DomainError.Offline), model.events.value)
                fixtures.history.historyFlow = reading(page(listOf(fixtures.event)))
                model.refresh()
                runCurrent()
                assertEquals(listOf(fixtures.event), (model.events.value as ReadState.Data).snapshot.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }

    @Test
    fun purchaseDetailsBlocksStaleDeleteAndUsesCurrentVersion() =
        runTest {
            val fixtures = ScenarioFixtures().withData()
            val model = fixtures.lot()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.lot.collect() }
            try {
                runCurrent()
                model.delete(purchase(period = period(remainingQuantity = 2, remainingCost = 67)))
                assertTrue(
                    fixtures.purchases.calls.all
                        .isEmpty(),
                )
                fixtures.purchases.deleteResult = Outcome.Success(Unit)
                model.delete(purchase())
                runCurrent()
                assertEquals(
                    "delete",
                    fixtures.purchases.calls.all
                        .single()
                        .method,
                )
                assertEquals(ActionState.Done, model.actionState.value)
            } finally {
                model.viewModelScope.cancel()
            }
        }
}
