package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Данные выкупа и передачи остатка */
@Serializable
internal class BuyoutDto(
    val id: String,
    val groupId: String,
    val sourcePeriodId: String,
    val sellerUserId: String,
    val buyerUserId: String,
    val agreedQuantity: Long,
    val priceMinor: Long,
    val newMode: String,
    val participantUserIds: List<String>,
    val state: String,
    val version: Long,
    val transferId: String?,
    val createdAt: String,
    val updatedAt: String,
    val productName: String? = null,
    val productUnit: String? = null,
)

/** Данные выкупа и передачи остатка */
@Serializable
internal class BuyoutResultDto(
    val buyout: BuyoutDto,
    val transfer: TransferDto?,
    val period: PeriodDto?,
    val asOf: String,
)

/** Данные выкупа и передачи остатка */
@Serializable
internal class TransferDto(
    val id: String,
    val sourcePeriodId: String,
    val targetPeriodId: String,
    val buyoutId: String?,
    val kind: String,
    val quantity: Long,
    val sourceCostMinor: Long,
    val priceMinor: Long,
    val createdAt: String,
)

/** Данные выкупа и передачи остатка */
@Serializable
internal class BuyoutCreateDto(
    val sourcePeriodId: String,
    val expectedOwnerUserId: String,
    val expectedRemainingQuantity: Long,
    val priceMinor: Long,
    val newMode: String,
    val participantUserIds: List<String>? = null,
)

/** Данные выкупа и передачи остатка */
@Serializable
internal class BuyoutActionDto(
    val action: String,
    val expectedVersion: Long,
)
