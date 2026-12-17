package ru.ngknn.nibby.data.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import ru.ngknn.nibby.data.repository.NetworkBuyoutRepository
import ru.ngknn.nibby.data.repository.NetworkCatalogRepository
import ru.ngknn.nibby.data.repository.NetworkConsumptionRepository
import ru.ngknn.nibby.data.repository.NetworkHistoryRepository
import ru.ngknn.nibby.data.repository.NetworkHouseholdRepository
import ru.ngknn.nibby.data.repository.NetworkInventoryRepository
import ru.ngknn.nibby.data.repository.NetworkLedgerRepository
import ru.ngknn.nibby.data.repository.NetworkPurchaseRepository
import ru.ngknn.nibby.data.session.KeystoreSessionStorage
import ru.ngknn.nibby.data.session.SessionStorage
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.repository.ConsumptionPreviewRepository
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.repository.HistoryRepository
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import javax.inject.Singleton

/** Связывает доменные интерфейсы с их сетевыми реализациями */
@Module
@InstallIn(SingletonComponent::class)
internal interface RepositoryModule {
    /** Защищенное хранилище сессии */
    @Binds
    fun storage(implementation: KeystoreSessionStorage): SessionStorage

    /** Репозиторий групп и членства */
    @Binds @Singleton
    fun groups(implementation: NetworkHouseholdRepository): HouseholdRepository

    /** Репозиторий каталога */
    @Binds @Singleton
    fun catalog(implementation: NetworkCatalogRepository): ProductCatalogRepository

    /** Репозиторий подтвержденного остатка */
    @Binds @Singleton
    fun inventory(implementation: NetworkInventoryRepository): InventoryRepository

    /** Репозиторий команд покупки */
    @Binds @Singleton
    fun purchases(implementation: NetworkPurchaseRepository): PurchaseRepository

    /** Репозиторий команд потребления */
    @Binds @Singleton
    fun consumption(implementation: NetworkConsumptionRepository): ConsumptionRepository

    /** Подключает чтение предварительного расчета */
    @Binds
    fun consumptionPreview(implementation: NetworkConsumptionRepository): ConsumptionPreviewRepository

    /** Репозиторий долгов и погашений */
    @Binds @Singleton
    fun ledger(implementation: NetworkLedgerRepository): LedgerRepository

    /** Репозиторий истории */
    @Binds @Singleton
    fun history(implementation: NetworkHistoryRepository): HistoryRepository

    /** Репозиторий выкупов */
    @Binds @Singleton
    fun buyouts(implementation: NetworkBuyoutRepository): BuyoutRepository
}
