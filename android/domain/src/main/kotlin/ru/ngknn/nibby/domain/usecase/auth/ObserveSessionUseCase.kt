package ru.ngknn.nibby.domain.usecase.auth

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.repository.AuthRepository

/** Наблюдает сессию для корневой навигации и ограничения доступа */
class ObserveSessionUseCase(
    private val repository: AuthRepository,
) {
    /** Возвращает последовательность состояний текущей сессии */
    operator fun invoke(): Flow<SessionState> = repository.observeSession()
}
