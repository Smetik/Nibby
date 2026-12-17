package ru.ngknn.nibby.domain.usecase.stock

import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.repository.ConsumptionPreviewRepository

/** Запрашивает предварительный расчет по текущему остатку */
class PreviewConsumptionUseCase(
    private val source: ConsumptionPreviewRepository,
) {
    /** Возвращает стоимость и изменение встречного баланса */
    suspend operator fun invoke(
        group: GroupId,
        input: ConsumptionInput,
    ) = source.quote(group, input)
}
