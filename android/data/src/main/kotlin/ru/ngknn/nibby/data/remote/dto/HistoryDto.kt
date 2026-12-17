package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** Поля события истории и его подробностей */
@Serializable
internal class HistoryEventDto(
    val id: String,
    val actorUserId: String,
    val kind: String,
    val sequence: Long,
    val resourceType: String,
    val resourceId: String,
    val quantity: Long?,
    val amountMinor: Long?,
    val beforeVersion: Long?,
    val afterVersion: Long?,
    val relatedIds: List<String>,
    val reason: String?,
    val createdAt: String,
    val details: JsonObject,
)

/** Поля события истории и его подробностей */
@Serializable
internal class StockOperationDto(
    val id: String,
    val periodId: String,
    val kind: String,
    val authorUserId: String,
    val quantity: Long,
    val costMinor: Long,
    val reason: String?,
    val cancelOfId: String?,
    val targetPeriodId: String?,
    val buyoutId: String?,
    val cancellationId: String?,
    val createdAt: String,
)

/** Поля события истории и его подробностей */
@Serializable
internal class StockHistoryDetailsDto(
    val type: String,
    val operation: StockOperationDto,
    val period: PeriodDto,
    val targetPeriod: PeriodDto?,
    val lotId: String,
    val name: String,
    val unit: String? = null,
)

/** Поля события истории и его подробностей */
@Serializable
internal class PurchaseHistoryDetailsDto(
    val type: String,
    val purchase: PurchaseLotDto,
    val previous: PurchaseLotDto?,
)

/** Поля события истории и его подробностей */
@Serializable
internal class DebtHistoryDetailsDto(
    val type: String,
    val operation: DebtOperationDto,
)

/** Поля события истории и его подробностей */
@Serializable
internal class BuyoutHistoryDetailsDto(
    val type: String,
    val buyout: BuyoutDto,
)

/** Поля события истории и его подробностей */
@Serializable
internal class GroupHistoryDetailsDto(
    val type: String,
    val targetUserId: String? = null,
    val beforeRole: String? = null,
    val afterRole: String? = null,
    val name: String? = null,
)
