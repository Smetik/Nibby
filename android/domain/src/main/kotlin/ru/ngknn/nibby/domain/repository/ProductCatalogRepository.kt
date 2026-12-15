package ru.ngknn.nibby.domain.repository

import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct

/** Каталог подсказок для формы покупки */
interface ProductCatalogRepository {
    /** Ищет продукт по проверенному штрихкоду */
    suspend fun lookup(barcode: Barcode): Outcome<CatalogProduct>
}
