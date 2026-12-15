package ru.ngknn.nibby.domain.model.catalog

import ru.ngknn.nibby.domain.model.Barcode
import java.time.Instant

/** Источник подсказки для ручного заполнения покупки */
enum class CatalogSource { OPEN_FOOD_FACTS, }

/** Подсказка названия по штрихкоду */
data class CatalogProduct(
    val barcode: Barcode,
    val name: String,
    val source: CatalogSource,
    val fetchedAt: Instant,
)
