package ru.ngknn.nibby.presentation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.ui.components.NibbyBottomBar
import ru.ngknn.nibby.presentation.ui.components.NibbyButton
import ru.ngknn.nibby.presentation.ui.components.NibbyButtonVariant
import ru.ngknn.nibby.presentation.ui.components.NibbyErrorCard
import ru.ngknn.nibby.presentation.ui.components.NibbyOfflineBanner
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRow
import ru.ngknn.nibby.presentation.ui.components.NibbyProductRowPlaceholder
import ru.ngknn.nibby.presentation.ui.components.NibbyTextField
import ru.ngknn.nibby.presentation.ui.components.NibbyViewSwitch
import ru.ngknn.nibby.presentation.ui.preview.sampleBottomBarItems
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme

/** Проверяет действия, ввод, выбор и семантику компонентов Nibby */
@RunWith(AndroidJUnit4::class)
class ComponentsTest {
    @get:Rule
    val compose = createComposeRule()

    /** Проверяет область нажатия и блокировку недоступных действий */
    @Test
    fun buttonsDispatchOnlyEnabledActions() {
        var actions = 0
        compose.setContent {
            NibbyTheme {
                Column {
                    NibbyButton("Добавить", { actions++ })
                    NibbyButton("Сохранить", { actions++ }, variant = NibbyButtonVariant.Secondary, enabled = false)
                    NibbyButton("Отправить", { actions++ }, loading = true)
                }
            }
        }

        compose
            .onNodeWithText("Добавить")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performTouchInput { click() }
        compose.onNodeWithText("Сохранить").assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithText(testText(R.string.nibby_loading)).assertIsNotEnabled().performTouchInput { click() }
        compose.runOnIdle { assertEquals(1, actions) }
    }

    /** Проверяет подтверждение кнопки с клавиатуры */
    @Test
    fun keyboardActivatesFocusedButton() {
        var selected = ""
        compose.setContent {
            NibbyTheme {
                Column {
                    NibbyButton("Добавить", { selected = "Добавить" })
                    NibbyButton("Повторить", { selected = "Повторить" })
                }
            }
        }

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.setInTouchMode(false)
        val firstButton = compose.onNodeWithText("Добавить")
        val retryButton = compose.onNodeWithText("Повторить")
        firstButton.performSemanticsAction(SemanticsActions.RequestFocus)
        firstButton.assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        retryButton.assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.Enter) }
        compose.runOnIdle { assertEquals("Повторить", selected) }
    }

    /** Проверяет фокус, обновление значения и семантику ошибки */
    @Test
    fun fieldExposesLabelValueAndError() {
        var entered = ""
        compose.setContent {
            NibbyTheme {
                var value by remember { mutableStateOf("") }
                Column {
                    NibbyTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            entered = it
                        },
                        label = "Количество",
                        placeholder = "200",
                        supportingText = "Доступно: 750 мл",
                        errorText = "Больше доступного остатка".takeIf { value == "800" },
                    )
                    NibbyTextField("200", {}, "Подтвержденное количество", enabled = false)
                }
            }
        }
        val field = compose.onNodeWithContentDescription("Количество")
        compose.onNodeWithText("Доступно: 750 мл").assertIsDisplayed()
        field.performClick().assertIsFocused().performTextInput("800")
        field.assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Error, "Больше доступного остатка"),
        )
        compose.onNodeWithText("800").assertIsDisplayed()
        compose.onNodeWithText("Доступно: 750 мл").assertDoesNotExist()
        compose.onNodeWithContentDescription("Подтвержденное количество").assertIsNotEnabled()
        compose.runOnIdle { assertEquals("800", entered) }
    }

    /** Проверяет маску пароля и выдачу исходного значения в обработчик */
    @Test
    fun passwordFieldMasksTextAndReturnsRawInput() {
        var entered = ""
        compose.setContent {
            NibbyTheme {
                var value by remember { mutableStateOf("") }
                NibbyTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        entered = it
                    },
                    label = "Пароль",
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        }
        val field = compose.onNodeWithContentDescription("Пароль")
        field.performClick().performTextInput("Nibby42")
        val layouts = mutableListOf<TextLayoutResult>()
        field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(
            "•••••••",
            layouts
                .single()
                .layoutInput.text.text,
        )
        compose.runOnIdle { assertEquals("Nibby42", entered) }
    }

    /** Проверяет перенос длинной подсказки в узком поле */
    @Test
    fun supportingTextWraps() {
        val hint = "Введите количество, которое вы использовали, в граммах или миллилитрах"
        compose.setContent {
            NibbyTheme {
                NibbyTextField("", {}, "Количество", Modifier.width(160.dp), supportingText = hint)
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(hint).assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            it(layouts)
        }
        assertTrue(layouts.single().lineCount > 1)
        assertTrue(!layouts.single().hasVisualOverflow)
    }

    /** Проверяет подписи запаса и доступ, описание офлайн-режима и повтор */
    @Test
    fun rowsAndStatusesExposeMeaningAndActions() {
        var productClicks = 0
        var retries = 0
        val offlineMessage = "Показаны сохраненные данные. Они могут быть неактуальны."
        compose.setContent {
            NibbyTheme {
                Column {
                    val image = painterResource(R.drawable.nibby_sample_milk)
                    NibbyProductRow("Молоко", "750 мл осталось", false, false, image, { productClicks++ })
                    NibbyProductRow("Йогурт", "120 мл осталось", true, true, image, { productClicks++ })
                    NibbyProductRowPlaceholder()
                    NibbyOfflineBanner("Нет подключения", offlineMessage, Modifier.fillMaxWidth())
                    NibbyErrorCard("Ошибка", "Сервер временно недоступен", "Повторить", { retries++ })
                }
            }
        }

        compose
            .onNodeWithText("Молоко")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, testText(R.string.nibby_product_shared)))
            .performClick()
        compose
            .onNodeWithText("Йогурт")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, testText(R.string.nibby_product_personal)))
        compose.onNodeWithText(testText(R.string.nibby_product_low_stock_label, "120 мл осталось")).assertIsDisplayed()
        compose.onNodeWithText(offlineMessage).assertIsDisplayed()
        compose.onNodeWithText("Повторить").assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            assertEquals(1, productClicks)
            assertEquals(1, retries)
        }
    }

    /** Проверяет единственный выбор и независимые области нажатия около соседнего сегмента */
    @Test
    fun switchesAndTabsDispatchEveryIndexAtNarrowWidth() {
        val viewActions = mutableListOf<Int>()
        val tabActions = mutableListOf<Int>()
        compose.setContent {
            NibbyTheme {
                var view by remember { mutableIntStateOf(0) }
                var tab by remember { mutableIntStateOf(0) }
                Column(Modifier.width(320.dp)) {
                    NibbyViewSwitch(view, {
                        view = it
                        viewActions.add(it)
                    }, Modifier.fillMaxWidth())
                    NibbyBottomBar(sampleBottomBarItems(), tab, {
                        tab = it
                        tabActions.add(it)
                    }, Modifier.fillMaxWidth())
                }
            }
        }

        val list = compose.onNodeWithText(testText(R.string.nibby_view_list))
        val shelves = compose.onNodeWithText(testText(R.string.nibby_view_shelves))
        val selected = SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)
        for (label in listOf(testText(R.string.nibby_view_list), testText(R.string.nibby_view_shelves))) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
                it(layouts)
            }
            assertEquals(1, layouts.single().lineCount)
        }
        assertTrue(list.getUnclippedBoundsInRoot().right <= shelves.getUnclippedBoundsInRoot().left)
        list.assertIsSelected().assertHeightIsAtLeast(48.dp).performTouchInput {
            click(Offset(right - 2f, centerY))
        }
        shelves.assertHeightIsAtLeast(48.dp).performTouchInput {
            click(Offset(left + 2f, centerY))
        }
        shelves.assertIsSelected()

        val tabs = listOf("Холодильник", "История", "Долги", "Группа").map { compose.onNodeWithText(it) }
        tabs.zipWithNext().forEach { (first, second) ->
            assertTrue(first.getUnclippedBoundsInRoot().right <= second.getUnclippedBoundsInRoot().left)
        }
        tabs.forEach { tab ->
            tab
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
                .performTouchInput { click(Offset(right - 2f, centerY)) }
            tab.assertIsSelected()
            compose.onAllNodes(selected).assertCountEquals(2)
        }

        compose.runOnIdle {
            assertEquals(listOf(0, 1), viewActions)
            assertEquals(listOf(0, 1, 2, 3), tabActions)
        }
    }

    /** Проверяет перенос длинной подписи и область нажатия при масштабе 200% */
    @Test
    fun bottomBarWrapsLongLabelWithoutASingleLetterLine() {
        compose.setContent {
            NibbyTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    NibbyBottomBar(sampleBottomBarItems(), selectedIndex = 3, onSelect = {}, modifier = Modifier.width(320.dp))
                }
            }
        }

        compose.onNodeWithText("Холодильник").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Холодильник", useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            it(layouts)
        }
        val layout = layouts.single()
        assertTrue(layout.lineCount > 1)
        assertTrue(!layout.hasVisualOverflow)
        for (line in 0 until layout.lineCount) {
            assertTrue(layout.getLineEnd(line, visibleEnd = true) - layout.getLineStart(line) > 1)
        }
    }
}

private fun testText(
    id: Int,
    vararg args: Any,
): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
