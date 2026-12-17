package ru.ngknn.nibby.presentation.flow

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ru.ngknn.nibby.domain.model.MoneyMinor

/** Хранит описание операции для отображения на выбранном языке */
internal data class UiText private constructor(
    @StringRes private val resource: Int,
    private val arguments: List<Any>,
) {
    constructor(
        @StringRes resource: Int,
        vararg arguments: Any,
    ) : this(resource, arguments.toList())

    /** Подставляет параметры в строку на текущем языке */
    @Composable
    fun resolve(): String {
        val values = Array<Any>(arguments.size) { Unit }
        for ((index, value) in arguments.withIndex()) {
            values[index] =
                when (value) {
                    is UiText -> value.resolve()
                    is MoneyMinor -> value.rubles()
                    else -> value
                }
        }
        return stringResource(resource, *values)
    }
}
