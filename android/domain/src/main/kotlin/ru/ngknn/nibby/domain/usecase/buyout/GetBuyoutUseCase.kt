package ru.ngknn.nibby.domain.usecase.buyout

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.repository.BuyoutRepository

/** Наблюдает предложение выкупа с версией и статусом */
class GetBuyoutUseCase(
    private val repository: BuyoutRepository,
) {
    /** Наблюдает состояние и версию предложения [id] в пределах [groupId] */
    operator fun invoke(
        groupId: GroupId,
        id: BuyoutId,
    ): Flow<ReadState<Buyout>> = repository.observeRequest(groupId, id)
}
