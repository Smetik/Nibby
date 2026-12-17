package ru.ngknn.nibby.presentation.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.testing.TestNavHostController
import androidx.navigation.toRoute
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.launch.BootstrapScreen
import ru.ngknn.nibby.presentation.launch.LaunchState
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun welcomeReplacesBootstrap() {
        lateinit var nav: TestNavHostController
        var state by mutableStateOf<LaunchState>(LaunchState.Checking)
        compose.setContent {
            val context = LocalContext.current
            nav =
                remember {
                    TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
                }
            NibbyTheme { NibbyNavHost(state, {}, {}, nav) }
        }
        compose.onNodeWithText(testText(R.string.session_check)).assertIsDisplayed()
        compose.runOnIdle { state = LaunchState.Groups(UserId(UUID(0, 1)), emptyList()) }
        compose.onNodeWithText(testText(R.string.welcome_title)).assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(nav.currentDestination?.hasRoute<GroupAccess>() == true)
            assertFalse(nav.popBackStack<Bootstrap>(inclusive = false))
        }
    }

    @Test
    fun bootstrapDisplaysTimeoutAndAllowsRetry() {
        var requests = 0
        compose.setContent {
            NibbyTheme { BootstrapScreen(LaunchState.Retry(DomainError.Timeout)) { requests++ } }
        }

        compose.onNodeWithText(testText(R.string.timeout_error)).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.retry)).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun typedLotArgumentsRoundTripThroughBackStack() {
        lateinit var nav: TestNavHostController
        compose.setContent {
            val context = LocalContext.current
            nav =
                remember {
                    TestNavHostController(context).apply {
                        navigatorProvider.addNavigator(ComposeNavigator())
                        graph =
                            createGraph(startDestination = Inventory) {
                                composable<Inventory> {}
                                composable<LotDetails> {}
                            }
                    }
                }
        }
        compose.runOnIdle {
            val route = LotDetails(UUID(0, 2).toString(), UUID(0, 3).toString(), consume = true)
            nav.navigate(route)
            assertEquals(route, nav.currentBackStackEntry?.toRoute<LotDetails>())
            assertEquals(UUID(0, 2), route.groupId.groupIdOrNull()?.value)
        }
    }
}

private fun testText(
    id: Int,
    vararg args: Any,
): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
