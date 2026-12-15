package ru.ngknn.nibby

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.domain.repository.AuthRepository
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.repository.HistoryRepository
import ru.ngknn.nibby.domain.repository.HouseholdRepository
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.repository.LedgerRepository
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import javax.inject.Inject
import javax.inject.Provider

/** Проверяет привязки всех сетевых репозиториев в графе приложения */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
class DataBindingsTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var auth: Provider<AuthRepository>

    @Inject lateinit var groups: Provider<HouseholdRepository>

    @Inject lateinit var catalog: Provider<ProductCatalogRepository>

    @Inject lateinit var inventory: Provider<InventoryRepository>

    @Inject lateinit var purchases: Provider<PurchaseRepository>

    @Inject lateinit var consumption: Provider<ConsumptionRepository>

    @Inject lateinit var ledger: Provider<LedgerRepository>

    @Inject lateinit var history: Provider<HistoryRepository>

    @Inject lateinit var buyouts: Provider<BuyoutRepository>

    /** Получает репозитории через доменные интерфейсы */
    @Test
    fun resolvesRepositoriesFromAppGraph() {
        hiltRule.inject()
        listOf(auth, groups, catalog, inventory, purchases, consumption, ledger, history, buyouts).forEach {
            assertSame(it.get(), it.get())
        }
    }
}
