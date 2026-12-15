package ru.ngknn.nibby.domain.usecase.catalog

import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.validation.InputValidation

/** Ищет подсказку названия для введенного или отсканированного кода */
class LookupProductUseCase(
    private val repository: ProductCatalogRepository,
) {
    /** Проверяет [rawBarcode] и возвращает подсказку названия или ошибку каталога */
    suspend operator fun invoke(rawBarcode: String): Outcome<CatalogProduct> =
        when (val parsed = InputValidation.parseBarcode(rawBarcode)) {
            is Outcome.Success -> repository.lookup(parsed.value)
            is Outcome.Failure -> parsed
            is Outcome.Indeterminate -> parsed
        }
}
