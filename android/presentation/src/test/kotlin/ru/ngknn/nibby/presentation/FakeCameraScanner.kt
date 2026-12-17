package ru.ngknn.nibby.presentation

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.BarcodeScanner

internal class FakeCameraScanner(
    private val frames: Flow<Outcome<String>>,
) : BarcodeScanner {
    override fun codes() = frames
}
