package ru.ngknn.nibby.domain.fixture

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.repository.BarcodeScanner

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeBarcodeScanner : BarcodeScanner {
    val calls = Calls()
    var stream: Flow<Outcome<String>> = emptyFlow()
    var subscriptions = 0
        private set

    override fun codes(): Flow<Outcome<String>> {
        calls.record("codes")
        subscriptions++
        return stream
    }
}
