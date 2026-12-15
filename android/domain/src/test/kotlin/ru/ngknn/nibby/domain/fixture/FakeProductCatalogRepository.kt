package ru.ngknn.nibby.domain.fixture

import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakeProductCatalogRepository : ProductCatalogRepository {
    val calls = Calls()
    var lookupResult: Outcome<CatalogProduct> = Outcome.Failure(DomainError.Offline)

    override suspend fun lookup(barcode: Barcode): Outcome<CatalogProduct> {
        calls.record("lookup", barcode)
        return lookupResult
    }
}
