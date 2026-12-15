package ru.ngknn.nibby.domain.usecase.buyout

import kotlinx.coroutines.flow.Flow
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ReadState
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.repository.BuyoutRepository
import ru.ngknn.nibby.domain.usecase.observePage

/** Наблюдает страницу предложений выкупа */
class GetBuyoutRequestsUseCase(
    private val repository: BuyoutRepository,
) {
    /** Возвращает поток страницы [page] с актуальностью снимка и смещением сервера */
    operator fun invoke(
        groupId: GroupId,
        page: PageRequest = PageRequest(),
    ): Flow<ReadState<Page<Buyout>>> = observePage(page) { repository.observeRequests(groupId, page) }
}
