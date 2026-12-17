package ru.ngknn.nibby.presentation.stock

import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import ru.ngknn.nibby.presentation.R
import ru.ngknn.nibby.presentation.flow.Submit
import ru.ngknn.nibby.presentation.flow.displayDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Редактирует календарную дату без преобразования в часовой пояс устройства */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PurchaseDateField(
    value: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val current = LocalDate.parse(value)
    Text(stringResource(R.string.purchase_date_label), style = MaterialTheme.typography.labelMedium)
    Submit(current.displayDate(), enabled) { open = true }
    if (open && enabled) {
        val picker =
            rememberDatePickerState(
                initialSelectedDateMillis = current.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                yearRange =
                    1..9999,
            )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        picker.selectedDateMillis?.let {
                            onChange(
                                Instant
                                    .ofEpochMilli(it)
                                    .atOffset(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .toString(),
                            )
                        }
                        open = false
                    },
                    enabled = picker.selectedDateMillis != null,
                ) { Text(stringResource(R.string.flow_confirm)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.flow_cancel)) } },
        ) { DatePicker(picker) }
    }
}
