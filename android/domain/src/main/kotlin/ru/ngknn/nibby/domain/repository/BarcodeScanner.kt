package ru.ngknn.nibby.domain.repository

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.Outcome

/** Источник кадров сканера с результатами распознавания штрихкода */
interface BarcodeScanner {
    /** Наблюдает распознавание до отмены сбора и передает сбой камеры как результат */
    fun codes(): Flow<Outcome<String>>
}
