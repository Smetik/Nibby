package ru.ngknn.nibby.presentation.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.inventory.InventoryAction
import ru.ngknn.nibby.presentation.inventory.InventoryContent
import ru.ngknn.nibby.presentation.inventory.InventoryMode
import ru.ngknn.nibby.presentation.inventory.InventoryScreen
import ru.ngknn.nibby.presentation.inventory.InventoryUiState
import ru.ngknn.nibby.presentation.inventory.LotAccounting
import ru.ngknn.nibby.presentation.inventory.LotItem
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class InventoryScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsRetryThenKeepsCachedItemsOnShelves() {
        var state by mutableStateOf(InventoryUiState(content = InventoryContent.Error(DomainError.Timeout), refreshing = false))
        val lot = LotItem(LotId(UUID(0, 1)), "Яйца", 8, ProductUnit.PCS, LotAccounting.PERSONAL)
        val actions = mutableListOf<InventoryAction>()
        compose.setContent {
            NibbyTheme {
                InventoryScreen(state, "Дом", { actions.add(it) }, {}, {}, {})
            }
        }
        compose.onNodeWithText(testText(R.string.inventory_error)).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.retry)).performClick()
        compose.runOnIdle {
            assertEquals(listOf(InventoryAction.Retry), actions)
            state =
                InventoryUiState(
                    mode = InventoryMode.SHELVES,
                    totalCount = 1,
                    content = InventoryContent.Content(listOf(lot)),
                    refreshing = false,
                    stale = true,
                    problem = DomainError.Offline,
                )
        }
        compose.onNodeWithText(testText(R.string.offline)).assertIsDisplayed()
        compose.onNodeWithText("Яйца").assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.unit_pcs, 8)).assertIsDisplayed()
    }

    @Test
    fun separatesEmptyStockFromEmptySearch() {
        var state by mutableStateOf(InventoryUiState(totalCount = 0, content = InventoryContent.NoStock, refreshing = false))
        var addCalls = 0
        compose.setContent {
            NibbyTheme {
                InventoryScreen(state, "Дом", {}, {}, { addCalls++ }, {})
            }
        }
        compose
            .onNodeWithText(
                InstrumentationRegistry
                    .getInstrumentation()
                    .targetContext.resources
                    .getQuantityString(R.plurals.inventory_products, 0, 0),
            ).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.inventory_empty)).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.add_product)).performClick()
        compose.runOnIdle {
            assertEquals(1, addCalls)
            state = state.copy(totalCount = 1, content = InventoryContent.NoMatches)
        }
        compose.onNodeWithText(testText(R.string.inventory_no_matches)).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.inventory_clear_filters)).assertIsDisplayed()
    }
}

private fun testText(
    id: Int,
    vararg args: Any,
): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
