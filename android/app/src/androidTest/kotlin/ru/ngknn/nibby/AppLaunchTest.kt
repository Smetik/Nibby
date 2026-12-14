package ru.ngknn.nibby

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import javax.inject.Inject

/** Проверяет запуск экрана с Hilt */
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
    }
}
