package ru.ngknn.nibby.presentation.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import ru.ngknn.nibby.domain.fixture.buyoutId
import ru.ngknn.nibby.domain.fixture.invite
import ru.ngknn.nibby.domain.fixture.operationId
import ru.ngknn.nibby.domain.fixture.other
import ru.ngknn.nibby.domain.fixture.profile
import ru.ngknn.nibby.domain.fixture.purchase
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.auth.PasswordRequestScreen
import ru.ngknn.nibby.presentation.auth.ProfileScreen
import ru.ngknn.nibby.presentation.auth.RegisterScreen
import ru.ngknn.nibby.presentation.auth.ResetPasswordScreen
import ru.ngknn.nibby.presentation.finance.BuyoutScreen
import ru.ngknn.nibby.presentation.finance.BuyoutsScreen
import ru.ngknn.nibby.presentation.finance.DebtDetailsScreen
import ru.ngknn.nibby.presentation.finance.DebtRequestScreen
import ru.ngknn.nibby.presentation.finance.DebtRequestsScreen
import ru.ngknn.nibby.presentation.finance.DebtsScreen
import ru.ngknn.nibby.presentation.fixtures.ScenarioFixtures
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.LocalOperationNotice
import ru.ngknn.nibby.presentation.group.ExitGroupScreen
import ru.ngknn.nibby.presentation.group.GroupEntryScreen
import ru.ngknn.nibby.presentation.group.GroupInvitationScreen
import ru.ngknn.nibby.presentation.group.GroupManageContent
import ru.ngknn.nibby.presentation.group.GroupMemberScreen
import ru.ngknn.nibby.presentation.history.HistoryEventScreen
import ru.ngknn.nibby.presentation.history.HistoryScreen
import ru.ngknn.nibby.presentation.stock.NewPurchaseScreen
import ru.ngknn.nibby.presentation.stock.PurchaseDetailsScreen
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme
import ru.ngknn.nibby.presentation.ui.theme.NibbyThemeMode

/** Проверяет экраны чтения с серверным снимком и ошибкой загрузки */
@RunWith(Parameterized::class)
class ScenarioScreensTest(
    private val screen: Screen,
) {
    @get:Rule val compose = createComposeRule()
    private val notices = mutableListOf<String>()
    private var copiedText: String? = null
    private var clipboardText: String? = null

    @Test
    fun rendersConfirmedData() {
        val fixtures = ScenarioFixtures().withData()
        render(fixtures)
        compose
            .onAllNodesWithText(screen.readyText(), substring = true)[0]
            .performScrollTo()
            .assertIsDisplayed()
        when (screen) {
            Screen.GROUP -> {
                checkClipboard()
            }

            Screen.MEMBER -> {
                compose.onNodeWithText(text(R.string.group_exclude)).assertDoesNotExist()
            }

            Screen.PROFILE -> {
                signOut()
                compose.runOnIdle { assertTrue(text(R.string.flow_done) in notices) }
            }

            Screen.CREATE_GROUP, Screen.JOIN_GROUP -> {
                submitGroup()
                compose.runOnIdle {
                    assertTrue(
                        fixtures.groups.calls.all
                            .any { it.method == "selectGroup" },
                    )
                }
            }

            Screen.REGISTER, Screen.RESET_REQUEST, Screen.RESET_PASSWORD -> {
                submitAccountForm()
                val method =
                    when (screen) {
                        Screen.REGISTER -> "register"
                        Screen.RESET_REQUEST -> "requestPasswordReset"
                        else -> "resetPassword"
                    }
                compose.runOnIdle {
                    assertTrue(
                        fixtures.auth.calls.all
                            .any { it.method == method },
                    )
                }
            }

            Screen.PURCHASE -> {
                compose.onNodeWithText(text(R.string.purchase_save)).performScrollTo().performClick()
                compose.runOnIdle {
                    assertTrue(
                        fixtures.purchases.calls.all
                            .any { it.method == "add" },
                    )
                }
            }

            else -> {
                Unit
            }
        }
    }

    @Test
    fun showsRetryWhenServerIsUnavailable() {
        render(ScenarioFixtures())
        when (screen) {
            Screen.PROFILE -> {
                signOut()
            }

            Screen.CREATE_GROUP, Screen.JOIN_GROUP -> {
                submitGroup()
            }

            Screen.REGISTER, Screen.RESET_REQUEST, Screen.RESET_PASSWORD -> {
                submitAccountForm()
            }

            else -> {
                val error = compose.onAllNodesWithText(
                    text(R.string.flow_read_failed)
                )[0]

                if (screen == Screen.PURCHASE) {
                    error.performScrollTo()
                }

                error.assertIsDisplayed()
                return
            }
        }
        compose.onNodeWithText(text(R.string.offline_error)).performScrollTo().assertIsDisplayed()
    }

    private fun submitAccountForm() {
        val email = "review@example.com"
        val password = "Testing-Password"
        val (values, action) =
            when (screen) {
                Screen.REGISTER -> listOf("Reviewer", email, password, password) to R.string.account_create
                Screen.RESET_REQUEST -> listOf(email) to R.string.account_send_link
                else -> listOf("a".repeat(32), password, password) to R.string.account_save_password
            }
        values.forEachIndexed { index, value ->
            compose.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextInput(value)
        }
        compose.onNode(hasText(text(action)) and hasClickAction()).performScrollTo().performClick()
    }

    private fun signOut() {
        compose.onNodeWithText(text(R.string.account_log_out)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.flow_confirm)).performClick()
    }

    private fun checkClipboard() {
        compose.onNodeWithText(text(R.string.group_invite)).performScrollTo().performClick()
        compose.onNodeWithText(invite.value).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(text(R.string.group_copy_code)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.group_code_copied)).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(invite.value, copiedText)
            assertEquals(invite.value, clipboardText)
        }
    }

    private fun submitGroup() {
        val creating = screen == Screen.CREATE_GROUP
        compose.onNode(hasSetTextAction()).performTextInput(if (creating) "Shared kitchen" else "AbCd-1234")
        val title = if (creating) R.string.create_group else R.string.group_join_title
        compose.onNode(hasText(text(title)) and hasClickAction()).performScrollTo().performClick()
    }

    private fun render(fixtures: ScenarioFixtures) {
        val content = screen.content(fixtures)
        compose.setContent {
            val platform = LocalClipboard.current
            val view = LocalView.current
            val clipboard =
                remember(platform, view) {
                    object : Clipboard by platform {
                        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                            platform.setClipEntry(clipEntry)
                            copiedText =
                                clipEntry
                                    ?.clipData
                                    ?.getItemAt(0)
                                    ?.text
                                    ?.toString()
                            if (view.hasWindowFocus()) {
                                clipboardText =
                                    platform
                                        .getClipEntry()
                                        ?.clipData
                                        ?.getItemAt(0)
                                        ?.text
                                        ?.toString()
                            }
                        }
                    }
                }
            CompositionLocalProvider(
                LocalOperationNotice provides { notices.add(it) },
                LocalClipboard provides clipboard,
            ) {
                NibbyTheme { content() }
            }
        }
    }

    enum class Screen {
        GROUP,
        MEMBER,
        EXIT,
        CREATE_GROUP,
        JOIN_GROUP,
        PROFILE,
        REGISTER,
        RESET_REQUEST,
        RESET_PASSWORD,
        PURCHASE,
        LOT,
        HISTORY,
        EVENT,
        DEBTS,
        DEBT,
        DEBT_REQUESTS,
        DEBT_REQUEST,
        BUYOUTS,
        BUYOUT,
        ;

        internal fun content(fixtures: ScenarioFixtures): @Composable () -> Unit =
            when (this) {
                GROUP -> {
                    fixtures.group().let { model ->
                        {
                            var invitationOpen by remember { mutableStateOf(false) }
                            if (invitationOpen) {
                                GroupInvitationScreen(model) { invitationOpen = false }
                            } else {
                                FlowPage(text(R.string.group)) { GroupManageContent(model, {}, {}, {}, {}, { invitationOpen = true }) }
                            }
                        }
                    }
                }

                MEMBER -> {
                    val group = fixtures.group()
                    val finance = fixtures.finance()
                    val page: @Composable () -> Unit = { GroupMemberScreen(other, {}, {}, group, finance) }
                    page
                }

                EXIT -> {
                    fixtures.group().let { model -> { ExitGroupScreen(model, {}, {}, {}, {}) } }
                }

                CREATE_GROUP, JOIN_GROUP -> {
                    fixtures.groupEntry().let { model ->
                        { GroupEntryScreen(this == CREATE_GROUP, {}, {}, model) }
                    }
                }

                PROFILE -> {
                    fixtures.account().let { model -> { ProfileScreen(NibbyThemeMode.System, {}, {}, model) } }
                }

                REGISTER -> {
                    fixtures.account().let { model -> { RegisterScreen({}, model) } }
                }

                RESET_REQUEST -> {
                    fixtures.account().let { model -> { PasswordRequestScreen({}, {}, model) } }
                }

                RESET_PASSWORD -> {
                    fixtures.account().let { model -> { ResetPasswordScreen({}, {}, model) } }
                }

                PURCHASE -> {
                    val model = fixtures.purchase()
                    model.edit {
                        it.copy(name = "Yogurt", unit = ProductUnit.PCS, quantity = "3", price = "1", mode = SplitMode.PERSONAL)
                    }
                    val content: @Composable () -> Unit = { NewPurchaseScreen({}, model) }
                    content
                }

                LOT -> {
                    fixtures.lot().let { model -> { PurchaseDetailsScreen({}, model) } }
                }

                HISTORY -> {
                    fixtures.history().let { model -> { HistoryScreen(model) {} } }
                }

                EVENT -> {
                    fixtures.history().let { model ->
                        { HistoryEventScreen(fixtures.event.id, {}, {}, {}, {}, model) }
                    }
                }

                DEBTS -> {
                    fixtures.finance().let { model -> { DebtsScreen(model, {}, {}) } }
                }

                DEBT -> {
                    fixtures.finance().let { model -> { DebtDetailsScreen(other, {}, model) } }
                }

                DEBT_REQUESTS -> {
                    fixtures.finance().let { model -> { DebtRequestsScreen({}, {}, model) } }
                }

                DEBT_REQUEST -> {
                    fixtures.finance().let { model -> { DebtRequestScreen(operationId, {}, model) } }
                }

                BUYOUTS -> {
                    fixtures.finance().let { model -> { BuyoutsScreen({}, {}, model) } }
                }

                BUYOUT -> {
                    fixtures.finance().let { model -> { BuyoutScreen(buyoutId, {}, model) } }
                }
            }

        internal fun readyText(): String =
            when (this) {
                MEMBER -> text(R.string.group_member_debt_blocks_removal)
                GROUP -> text(R.string.group_members)
                EXIT -> text(R.string.group_leave)
                CREATE_GROUP -> text(R.string.group_intro)
                JOIN_GROUP -> text(R.string.group_join_hint)
                PROFILE -> profile.email
                REGISTER -> text(R.string.account_intro)
                RESET_REQUEST -> text(R.string.account_email_hint)
                RESET_PASSWORD -> text(R.string.account_new_password)
                PURCHASE -> text(R.string.purchase_new)
                LOT, HISTORY, EVENT -> purchase().name
                DEBTS -> text(R.string.debt_outgoing)
                DEBT -> text(R.string.debt_no_charges)
                DEBT_REQUESTS, DEBT_REQUEST -> text(R.string.debt_pending)
                BUYOUTS, BUYOUT -> text(R.string.buyout_pending)
            }
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun screens(): List<Screen> = Screen.entries
    }
}

private fun text(resource: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(resource)
