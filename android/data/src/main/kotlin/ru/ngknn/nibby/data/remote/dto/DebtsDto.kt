package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class ChargeDto(
    val id: String,
    val periodId: String,
    val consumptionId: String?,
    val debtorUserId: String,
    val creditorUserId: String,
    val amountMinor: Long,
    val settledMinor: Long,
    val offsetMinor: Long,
    val outstandingMinor: Long,
    val sequence: Long,
    val voided: Boolean,
    val createdAt: String,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class AllocationDto(
    val id: String,
    val chargeId: String,
    val debtOperationId: String,
    val amountMinor: Long,
    val position: Int,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class OffsetDto(
    val id: String,
    val firstChargeId: String,
    val secondChargeId: String,
    val amountMinor: Long,
    val sequence: Long,
    val reversedByEventId: String?,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtPairDto(
    val firstUserId: String,
    val secondUserId: String,
    val debtorUserId: String?,
    val creditorUserId: String?,
    val amountMinor: Long,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtDetailsDto(
    val balance: DebtPairDto,
    val items: List<ChargeDetailDto>,
    val nextOffset: Int?,
    val asOf: String,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtOperationDto(
    val id: String,
    val groupId: String,
    val kind: String,
    val debtorUserId: String,
    val creditorUserId: String,
    val initiatorUserId: String,
    val amountMinor: Long,
    val state: String,
    val version: Long,
    val createdAt: String,
    val resolvedAt: String?,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtOperationCreateDto(
    val kind: String,
    val debtorUserId: String,
    val creditorUserId: String,
    val amountMinor: Long,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtDecisionDto(
    val decision: String,
    val expectedVersion: Long,
    val reason: String? = null,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtOperationResultDto(
    val operation: DebtOperationDto,
    val allocations: List<AllocationDto>,
    val balance: DebtPairDto,
    val asOf: String,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class ChargeSourceDto(
    val lotId: String,
    val name: String,
    val purchaseDate: String,
    val mode: String,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtSettlementDto(
    val allocation: AllocationDto,
    val operation: DebtOperationDto,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class DebtOffsetDto(
    val offset: OffsetDto,
    val counterCharge: ChargeDto,
    val counterSource: ChargeSourceDto,
)

/** Данные начислений, балансов и долговых операций */
@Serializable
internal class ChargeDetailDto(
    val charge: ChargeDto,
    val source: ChargeSourceDto,
    val settlements: List<DebtSettlementDto>,
    val offsets: List<DebtOffsetDto>,
)
