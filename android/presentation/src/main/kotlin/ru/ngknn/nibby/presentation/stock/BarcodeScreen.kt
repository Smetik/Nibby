package ru.ngknn.nibby.presentation.stock

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.usecase.catalog.LookupProductUseCase
import ru.ngknn.nibby.domain.usecase.catalog.ScanBarcodeUseCase
import ru.ngknn.nibby.domain.validation.InputValidation
import ru.ngknn.nibby.presentation.LocalBarcodePreview
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.Field
import ru.ngknn.nibby.presentation.flow.FlowPage
import ru.ngknn.nibby.presentation.flow.Option
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.messageRes
import ru.ngknn.nibby.presentation.problemOrNull
import javax.inject.Inject

internal data class BarcodeState(
    val searching: Boolean = false,
    val result: Outcome<CatalogProduct>? = null,
)

/** Ищет товар по введенному или распознанному штрихкоду */
@HiltViewModel
internal class BarcodeViewModel
    @Inject
    constructor(
        private val lookup: LookupProductUseCase,
        private val scanBarcode: ScanBarcodeUseCase,
    ) : ViewModel() {
        private val mutable = MutableStateFlow(BarcodeState())
        val state = mutable.asStateFlow()

        /** Принимает первый подходящий код от сканера */
        fun scan() = scanBarcode()

        /** Ищет продукт по текущему коду */
        fun search(code: String) {
            if (state.value.searching) return
            mutable.value = BarcodeState(searching = true)
            viewModelScope.launch { mutable.value = BarcodeState(result = lookup(code)) }
        }

        /** Сбрасывает результат после изменения кода */
        fun clear() {
            if (!state.value.searching) mutable.value = BarcodeState()
        }
    }

@Composable
internal fun BarcodeScreen(
    onBack: () -> Unit,
    onPurchase: (String?, String?) -> Unit,
    model: BarcodeViewModel = hiltViewModel(),
    hasCamera: Boolean = LocalContext.current.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY),
) {
    val state by model.state.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var cameraError by rememberSaveable { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val activity = context.findActivity()
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
            scanning = allowed
            requested = true
        }
    val preview = LocalBarcodePreview.current
    val active = scanning && granted && lifecycle == Lifecycle.State.RESUMED
    LaunchedEffect(active, model) {
        if (active) {
            model.scan().collect { result ->
                scanning = false
                when (result) {
                    is Outcome.Success -> {
                        code = result.value.value
                        model.search(code)
                    }

                    is Outcome.Failure, is Outcome.Indeterminate -> {
                        cameraError = result.problemOrNull()?.messageRes()
                    }
                }
            }
        }
    }
    FlowPage(stringResource(R.string.barcode_title), onBack) {
        Text(stringResource(R.string.camera_rationale))
        if (active) {
            preview(Modifier.fillMaxWidth().height(220.dp))
            Option(stringResource(R.string.camera_stop)) { scanning = false }
        } else if (!hasCamera) {
            Text(stringResource(R.string.camera_unavailable))
        } else if (!granted && requested &&
            activity?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } == true
        ) {
            Text(stringResource(R.string.camera_permission_denied))
            Option(stringResource(R.string.camera_settings)) {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            }
        } else {
            if (!granted && requested) Text(stringResource(R.string.camera_permission_denied))
            Submit(stringResource(R.string.camera_start), !state.searching) {
                cameraError = null
                if (granted) scanning = true else permission.launch(Manifest.permission.CAMERA)
            }
        }
        cameraError?.let { Text(stringResource(it)) }
        val error = state.result?.problemOrNull()
        val parsedBarcode = (InputValidation.parseBarcode(code) as? Outcome.Success)?.value
        Field(
            stringResource(R.string.barcode_label),
            code,
            {
                code = it
                model.clear()
            },
            if (code.isNotBlank() && parsedBarcode == null) stringResource(R.string.barcode_validation) else null,
            KeyboardType.Number,
            enabled = !state.searching && !active,
        )
        if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        val product = (state.result as? Outcome.Success)?.value
        if (product != null) {
            Text(product.name)
            Submit(stringResource(R.string.barcode_add_purchase)) { onPurchase(product.barcode.value, product.name) }
        } else {
            if (error != null && error !is DomainError.Validation) Text(stringResource(error.messageRes()))
            Submit(stringResource(R.string.barcode_find), parsedBarcode != null && !state.searching && !active) { model.search(code) }
        }
        Option(stringResource(R.string.barcode_add_manual)) { onPurchase(parsedBarcode?.value, null) }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
