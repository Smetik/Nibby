package ru.ngknn.nibby.domain.repository

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot

/** Серверные команды изменения покупки */
interface PurchaseRepository {
    /** Добавляет отдельную партию по условиям покупки */
    suspend fun add(
        groupId: GroupId,
        input: NewPurchase,
        context: CommandContext,
    ): Outcome<PurchaseLot>

    /** Применяет один вид правки с переданной версией партии */
    suspend fun update(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        change: PurchaseChange,
        context: CommandContext,
    ): Outcome<PurchaseLot>

    /** Запрашивает удаление партии с переданной версией */
    suspend fun delete(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        context: CommandContext,
    ): Outcome<Unit>
}
