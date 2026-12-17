package ru.ngknn.nibby.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** Предварительный просмотр камеры, предоставляемый приложением */
val LocalBarcodePreview = staticCompositionLocalOf<@Composable (Modifier) -> Unit> { {} }
