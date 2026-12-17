package ru.ngknn.nibby.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ru.ngknn.nibby.data.repository.NetworkAuthRepository
import ru.ngknn.nibby.domain.repository.AuthRepository

/** Подключает реализацию сессии приложения */
@Module
@InstallIn(SingletonComponent::class)
abstract class AuthModule {
    /** Репозиторий сессии */
    @Binds
    internal abstract fun auth(implementation: NetworkAuthRepository): AuthRepository
}
