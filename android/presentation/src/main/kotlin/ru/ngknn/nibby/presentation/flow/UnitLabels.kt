package ru.ngknn.nibby.presentation.flow

import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.presentation.R

/** Подбирает подпись единицы для формы и описания операции */
internal fun ProductUnit.labelRes(): Int =
    when (this) {
        ProductUnit.G -> R.string.quantity_grams
        ProductUnit.ML -> R.string.quantity_ml
        ProductUnit.PCS -> R.string.quantity_pieces
    }
