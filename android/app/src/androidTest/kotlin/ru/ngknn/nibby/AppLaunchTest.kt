package ru.ngknn.nibby

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.UninstallModules
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.data.di.AuthModule
import ru.ngknn.nibby.data.hardware.CameraModule
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.auth.LoginInput
import ru.ngknn.nibby.domain.model.auth.LogoutOutcome
import ru.ngknn.nibby.domain.model.auth.RegisterInput
import ru.ngknn.nibby.domain.model.auth.ResetPasswordInput
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SignOutReason
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.repository.BarcodeScanner
import ru.ngknn.nibby.presentation.R
import javax.inject.Inject

/** Проверяет запуск экрана с Hilt */
@UninstallModules(AuthModule::class, CameraModule::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class AppLaunchTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    @ApplicationContext
    lateinit var applicationContext: Context

    /** Проверяет заголовок и контекст приложения */
    @Test
    fun startsWithComposeAndHilt() {
        hiltRule.inject()

        val targetApplication = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        assertSame(targetApplication, applicationContext)
        composeRule.onNodeWithText("Nibby").assertIsDisplayed()
        composeRule.onNodeWithText(testText(R.string.login_action)).assertIsDisplayed()
        composeRule.onNodeWithText(testText(R.string.login_action)).performScrollTo().performClick()
        composeRule.onNodeWithText(testText(R.string.login_forgot_password)).performClick()
        composeRule.onNodeWithText(testText(R.string.account_send_link)).assertIsDisplayed()
        composeRule.onNodeWithText(testText(R.string.account_have_token)).performClick()
        composeRule.onNodeWithText(testText(R.string.account_save_password)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(testText(R.string.back)).performClick()
        composeRule.onNodeWithContentDescription(testText(R.string.back)).performClick()
        composeRule.onNodeWithText(testText(R.string.register)).performScrollTo().performClick()
        composeRule.onNodeWithText(testText(R.string.account_intro)).performScrollTo().assertIsDisplayed()
    }

    /** Проверяет понятную сетевую ошибку после отправки заполненной формы */
    @Test
    fun validLoginFormShowsOfflineMessage() {
        hiltRule.inject()
        composeRule.onAllNodes(hasSetTextAction())[0].performTextInput("review@example.com")
        composeRule.onAllNodes(hasSetTextAction())[1].performTextInput("Testing-Password")
        composeRule.onNodeWithText(testText(R.string.login_action)).performScrollTo().performClick()
        composeRule.onNodeWithText(testText(R.string.offline_error)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(testText(R.string.password_invalid)).assertDoesNotExist()
    }

    @Test
    fun usesSystemBarAppearanceOfSavedThemeAfterActivityRecreation() {
        hiltRule.inject()
        val preferences = composeRule.activity.getPreferences(Context.MODE_PRIVATE)
        val original = preferences.getString("theme", null)
        try {
            for ((mode, lightBars) in listOf("Dark" to false, "Light" to true)) {
                assertTrue(preferences.edit().putString("theme", mode).commit())
                composeRule.activityRule.scenario.recreate()
                composeRule.runOnIdle {
                    val window = composeRule.activity.window
                    val insets = WindowCompat.getInsetsController(window, window.decorView)
                    assertEquals(lightBars, insets.isAppearanceLightStatusBars)
                    assertEquals(lightBars, insets.isAppearanceLightNavigationBars)
                }
            }
        } finally {
            preferences.edit().putString("theme", original).commit()
        }
    }

    /** Фиксирует сессию и ответ сканера для тестов без сервера и камеры */
    @Module
    @InstallIn(SingletonComponent::class)
    object TestDeviceModule {
        /** Возвращает сценарий входа с воспроизводимым сетевым сбоем */
        @Provides
        fun auth(): AuthRepository =
            object : AuthRepository {
                override fun observeSession() = flowOf(SessionState.SignedOut(SignOutReason.NO_SESSION))

                override suspend fun register(input: RegisterInput) = Outcome.Failure(DomainError.Offline)

                override suspend fun login(input: LoginInput) = Outcome.Failure(DomainError.Offline)

                override suspend fun logout() = Outcome.Success(LogoutOutcome.ServerClosed)

                override suspend fun requestPasswordReset(email: String) = Outcome.Success(Unit)

                override suspend fun resetPassword(input: ResetPasswordInput) = Outcome.Success(Unit)
            }

        /** Возвращает один заранее заданный штрихкод */
        @Provides
        fun scanner(): BarcodeScanner =
            object : BarcodeScanner {
                override fun codes() = flowOf(Outcome.Success("4601234567893"))
            }
    }

    private fun testText(
        id: Int,
        vararg args: Any,
    ): String = composeRule.activity.getString(id, *args)
}
