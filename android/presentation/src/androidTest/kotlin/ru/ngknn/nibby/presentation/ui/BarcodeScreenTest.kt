package ru.ngknn.nibby.presentation.ui

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.core.app.ActivityOptionsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.BarcodeScanner
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.usecase.catalog.LookupProductUseCase
import ru.ngknn.nibby.domain.usecase.catalog.ScanBarcodeUseCase
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.stock.BarcodeScreen
import ru.ngknn.nibby.presentation.stock.BarcodeViewModel
import ru.ngknn.nibby.presentation.ui.theme.NibbyTheme

/** Проверяет доступность ручного ввода после отказа в разрешении */
@RunWith(AndroidJUnit4::class)
class BarcodeScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cameraDenialKeepsManualPurchaseAvailable() {
        val registry =
            object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?,
                ) {
                    dispatchResult(requestCode, false)
                }
            }
        val owner =
            object : ActivityResultRegistryOwner {
                override val activityResultRegistry = registry
            }
        val model = barcodeModel()
        var manual = false
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                NibbyTheme {
                    BarcodeScreen({}, { _, _ -> manual = true }, model, hasCamera = true)
                }
            }
        }

        compose.onNodeWithText(testText(R.string.camera_start)).performClick()
        compose.onNodeWithText(testText(R.string.camera_permission_denied)).assertIsDisplayed()
        compose.onNodeWithText(testText(R.string.barcode_add_manual)).performScrollTo().performClick()
        compose.runOnIdle { assertTrue(manual) }
    }

    @Test
    fun manualBarcodeSurvivesSavedStateRestoration() {
        val restoration = StateRestorationTester(compose)
        val model = barcodeModel()
        var submitted: String? = null
        restoration.setContent {
            NibbyTheme {
                BarcodeScreen({}, { code, _ -> submitted = code }, model, hasCamera = false)
            }
        }
        compose.onNodeWithText(testText(R.string.barcode_find)).performScrollTo().assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("123")
        compose.onNode(hasSetTextAction()).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Error, testText(R.string.barcode_validation)),
        )
        compose.onNodeWithText(testText(R.string.barcode_find)).performScrollTo().assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("4601234567893")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(testText(R.string.barcode_add_manual)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("4601234567893", submitted) }
    }

    private fun barcodeModel(): BarcodeViewModel {
        val catalog =
            object : ProductCatalogRepository {
                override suspend fun lookup(barcode: Barcode) = Outcome.Failure(DomainError.Offline)
            }
        val scanner =
            object : BarcodeScanner {
                override fun codes() = emptyFlow<Outcome<String>>()
            }
        return BarcodeViewModel(LookupProductUseCase(catalog), ScanBarcodeUseCase(scanner))
    }
}

private fun testText(
    id: Int,
    vararg args: Any,
): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)
