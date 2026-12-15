package ru.ngknn.nibby.domain.usecase.buyout

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.buyout.BuyoutAction
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutTarget
import ru.ngknn.nibby.domain.repository.BuyoutRepository

/** Подтверждает получение оплаты и возвращает результат передачи остатка */
class ConfirmBuyoutUseCase(
    private val repository: BuyoutRepository,
) {
    /** Передает подтверждение по версии [target] и возвращает сохраненную квитанцию передачи */
    suspend operator fun invoke(
        groupId: GroupId,
        target: BuyoutTarget,
        context: CommandContext,
    ): Outcome<BuyoutResult> = repository.act(groupId, target, BuyoutAction.CONFIRM_PAYMENT, context)
}
