package ru.ngknn.nibby.domain.fixture

import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.repository.PurchaseRepository

/** Подставляет ответы и записывает параметры для проверки сценариев */
internal class FakePurchaseRepository : PurchaseRepository {
    val calls = Calls()
    var addResult: Outcome<PurchaseLot> = Outcome.Failure(DomainError.Offline)
    var updateResult: Outcome<PurchaseLot> = Outcome.Failure(DomainError.Offline)
    var deleteResult: Outcome<Unit> = Outcome.Failure(DomainError.Offline)

    override suspend fun add(
        groupId: GroupId,
        input: NewPurchase,
        context: CommandContext,
    ): Outcome<PurchaseLot> {
        calls.record("add", groupId, input, context)
        return addResult
    }

    override suspend fun update(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        change: PurchaseChange,
        context: CommandContext,
    ): Outcome<PurchaseLot> {
        calls.record("update", groupId, lotId, expectedVersion, change, context)
        return updateResult
    }

    override suspend fun delete(
        groupId: GroupId,
        lotId: LotId,
        expectedVersion: ResourceVersion,
        context: CommandContext,
    ): Outcome<Unit> {
        calls.record("delete", groupId, lotId, expectedVersion, context)
        return deleteResult
    }
}
