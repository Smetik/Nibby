package ru.ngknn.nibby.domain.repository

import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionQuote

/** Читает серверный расчет без изменения запасов и долгов */
fun interface ConsumptionPreviewRepository {
    /** Рассчитывает стоимость выбранного количества и баланс после потребления */
    suspend fun quote(
        group: GroupId,
        input: ConsumptionInput,
    ): Outcome<ConsumptionQuote>
}
