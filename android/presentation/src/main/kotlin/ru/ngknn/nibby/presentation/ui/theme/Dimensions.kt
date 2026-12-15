package ru.ngknn.nibby.presentation.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Общие отступы Nibby и минимальный размер области нажатия */
object NibbySpacing {
    val extraSmall = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val large = 16.dp
    val extraLarge = 24.dp
    val section = 32.dp
    val screen = 18.dp
    val minTouchTarget = 48.dp
}

internal val NibbyBorderWidth = 1.dp

private val ControlShape = RoundedCornerShape(12.dp)
private val CardShape = RoundedCornerShape(16.dp)

internal val NibbyShapes =
    Shapes(
        extraSmall = ControlShape,
        small = ControlShape,
        medium = ControlShape,
        large = CardShape,
        extraLarge = CardShape,
    )
