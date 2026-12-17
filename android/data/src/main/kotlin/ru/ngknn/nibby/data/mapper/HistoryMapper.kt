package ru.ngknn.nibby.data.mapper

import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import ru.ngknn.nibby.data.remote.dto.BuyoutHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.DebtHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.GroupHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.HistoryEventDto
import ru.ngknn.nibby.data.remote.dto.PurchaseHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.StockHistoryDetailsDto
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.history.HistoryDetails
import ru.ngknn.nibby.domain.model.history.HistoryEvent
import ru.ngknn.nibby.domain.model.history.HistoryKind
import ru.ngknn.nibby.domain.model.history.HistoryResourceRef
import java.time.Instant

/** Читает типизированный снимок события и проверяет принадлежность вложенных данных */
internal fun HistoryEventDto.toDomain(groupId: GroupId): HistoryEvent {
    val details =
        when (details["type"]?.jsonPrimitive?.content) {
            "STOCK" -> {
                wireJson.decodeFromJsonElement<StockHistoryDetailsDto>(details).let {
                    HistoryDetails.Stock(
                        it.operation.toDomain(),
                        it.period.toDomain(),
                        it.targetPeriod?.toDomain(),
                        LotId(it.lotId.uuid()),
                        it.name,
                        it.unit?.let(ProductUnit::valueOf),
                    )
                }
            }

            "PURCHASE" -> {
                wireJson.decodeFromJsonElement<PurchaseHistoryDetailsDto>(details).let {
                    val purchase = it.purchase.toDomain()
                    require(purchase.groupId == groupId)
                    HistoryDetails.Purchase(purchase, it.previous?.toDomain())
                }
            }

            "DEBT" -> {
                wireJson.decodeFromJsonElement<DebtHistoryDetailsDto>(details).let {
                    val operation = it.operation.toDomain()
                    require(operation.groupId == groupId)
                    HistoryDetails.Debt(operation)
                }
            }

            "BUYOUT" -> {
                wireJson.decodeFromJsonElement<BuyoutHistoryDetailsDto>(details).let {
                    val buyout = it.buyout.toDomain()
                    require(buyout.groupId == groupId)
                    HistoryDetails.BuyoutDetails(buyout)
                }
            }

            "GROUP" -> {
                wireJson.decodeFromJsonElement<GroupHistoryDetailsDto>(details).let {
                    HistoryDetails.GroupAction(
                        it.targetUserId?.uuid()?.let(::UserId),
                        it.beforeRole?.let(GroupRole::valueOf),
                        it.afterRole?.let(GroupRole::valueOf),
                        it.name,
                    )
                }
            }

            else -> {
                throw IllegalArgumentException()
            }
        }
    return HistoryEvent.create(
        HistoryEventId(id.uuid()),
        UserId(actorUserId.uuid()),
        HistoryKind(kind),
        sequence,
        HistoryResourceRef(resourceType, resourceId.uuid()),
        quantity?.let(::Quantity),
        amountMinor?.let(::MoneyMinor),
        beforeVersion?.let(::ResourceVersion),
        afterVersion?.let(::ResourceVersion),
        relatedIds.map { it.uuid() },
        reason,
        Instant.parse(createdAt),
        details,
    )
}
