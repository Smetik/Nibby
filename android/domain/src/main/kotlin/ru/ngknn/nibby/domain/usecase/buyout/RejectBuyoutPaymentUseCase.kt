package ru.ngknn.nibby.domain.usecase.buyout

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.repository.BuyoutRepository

/** Передает отказ продавца подтвердить оплату */
class RejectBuyoutPaymentUseCase(
    private val repository: BuyoutRepository,
) {
    /** Отклоняет отметку оплаты по версии [target] и возвращает ответ сервера */
    suspend operator fun invoke(
        groupId: GroupId,
        target: BuyoutTarget,
        context: CommandContext,
    ): Outcome<BuyoutResult> = repository.act(groupId, target, BuyoutAction.REJECT_PAYMENT, context)
}
