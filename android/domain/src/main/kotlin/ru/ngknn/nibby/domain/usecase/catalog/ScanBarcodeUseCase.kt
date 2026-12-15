package ru.ngknn.nibby.domain.usecase.catalog

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.take
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.isBarcode
import ru.ngknn.nibby.domain.repository.BarcodeScanner

/** Останавливает сканирование при первом допустимом коде или ошибке камеры */
class ScanBarcodeUseCase(
    private val repository: BarcodeScanner,
) {
    /** Возвращает поток, завершающийся после первого пригодного кода или аппаратной ошибки */
    operator fun invoke(): Flow<Outcome<Barcode>> =
        repository
            .codes()
            .mapNotNull { result ->
                when (result) {
                    is Outcome.Success -> result.value.takeIf(::isBarcode)?.let { Outcome.Success(Barcode(it)) }
                    is Outcome.Failure -> result
                    is Outcome.Indeterminate -> result
                }
            }.take(1)
}
