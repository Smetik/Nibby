package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Данные запасов и каталога на границе API */
@Serializable
internal class PeriodDto(
    val id: String,
    val lotId: String,
    val ownerKind: String,
    val ownerUserId: String?,
    val mode: String?,
    val baseQuantity: Long,
    val baseCostMinor: Long,
    val remainingQuantity: Long,
    val remainingCostMinor: Long,
    val state: String,
    val openedAt: String,
    val closedAt: String?,
    val shares: List<SplitShareDto>,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class PurchaseLotDto(
    val id: String,
    val groupId: String,
    val name: String,
    val unit: String,
    val barcode: String?,
    val initialQuantity: Long,
    val initialCostMinor: Long,
    val purchaseDate: String,
    val payerUserId: String,
    val authorUserId: String,
    val state: String,
    val version: Long,
    val currentPeriod: PeriodDto?,
    val createdAt: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class SplitShareDto(
    val userId: String,
    val amountMinor: Long,
    val roundingOrder: Int,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class ConsumptionDto(
    val id: String,
    val periodId: String,
    val authorUserId: String,
    val quantity: Long,
    val costMinor: Long,
    val createdAt: String,
    val cancellationId: String?,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class CancellationDto(
    val id: String,
    val consumptionId: String,
    val authorUserId: String,
    val reason: String,
    val quantity: Long,
    val costMinor: Long,
    val createdAt: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class DispositionDto(
    val id: String,
    val periodId: String,
    val authorUserId: String,
    val kind: String,
    val quantity: Long,
    val costMinor: Long,
    val reason: String?,
    val createdAt: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class ConsumedResultDto(
    val consumption: ConsumptionDto,
    val period: PeriodDto,
    val charges: List<ChargeDto>,
    val asOf: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class CancellationResultDto(
    val cancellation: CancellationDto,
    val period: PeriodDto,
    val voidedChargeIds: List<String>,
    val reversedOffsetIds: List<String>,
    val asOf: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class DispositionResultDto(
    val disposition: DispositionDto,
    val period: PeriodDto,
    val transfer: TransferLinkDto?,
    val asOf: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class PurchaseCreateDto(
    val name: String,
    val unit: String,
    val barcode: String? = null,
    val quantity: Long,
    val totalCostMinor: Long,
    val purchaseDate: String,
    val payerUserId: String,
    val mode: String,
    val participantUserIds: List<String>? = null,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class PurchaseFinancialChangeDto(
    val changeKind: String,
    val expectedVersion: Long,
    val quantity: Long,
    val totalCostMinor: Long,
    val mode: String,
    val participantUserIds: List<String>? = null,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class ConsumptionCreateDto(
    val periodId: String,
    val quantity: Long,
    val expectedCostMinor: Long? = null,
    val expectedBalanceAfterMinor: Long? = null,
)

/** Данные предварительного расчета с сервера */
@Serializable
internal class ConsumptionQuoteDto(
    val periodId: String,
    val quantity: Long,
    val costMinor: Long,
    val balanceBeforeMinor: Long,
    val balanceAfterMinor: Long,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class CancellationCreateDto(
    val reason: String,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class DispositionCreateDto(
    val periodId: String,
    val kind: String,
    val reason: String? = null,
    val quantity: Long? = null,
)

/** Данные запасов и каталога на границе API */
@Serializable
internal class CatalogProductDto(
    val barcode: String,
    val name: String,
    val source: String,
    val fetchedAt: String,
)

/** Ссылка на передачу периода при распоряжении запасом */
@Serializable
internal class TransferLinkDto(
    val id: String,
    val sourcePeriodId: String,
    val targetPeriodId: String,
)
