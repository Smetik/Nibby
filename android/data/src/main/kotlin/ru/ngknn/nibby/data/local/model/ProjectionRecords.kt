package ru.ngknn.nibby.data.local.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Известные типы подробностей журнала */
@Serializable
internal sealed interface HistoryDetailRecord

/** Сводка группы без кода приглашения */
@Serializable
internal class GroupRecord(
    val id: String,
    val name: String,
    val currencyCode: String,
    val myRole: String,
    val createdAt: String,
)

/** Подтвержденное членство */
@Serializable
internal class MembershipRecord(
    val id: String,
    val groupId: String,
    val userId: String,
    val displayName: String,
    val role: String,
    val state: String,
    val joinedAt: String,
    val endedAt: String?,
)

/** Карточка партии */
@Serializable
internal class PurchaseLotRecord(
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
    val currentPeriod: PeriodRecord?,
    val createdAt: String,
)

/** Учетный период партии */
@Serializable
internal class PeriodRecord(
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
    val shares: List<SplitShareRecord>,
)

/** Сохраненная доля участника */
@Serializable
internal class SplitShareRecord(
    val userId: String,
    val amountMinor: Long,
    val roundingOrder: Int,
)

/** Баланс пары */
@Serializable
internal class DebtPairRecord(
    val firstUserId: String,
    val secondUserId: String,
    val debtorUserId: String?,
    val creditorUserId: String?,
    val amountMinor: Long,
)

/** Начисление */
@Serializable
internal class ChargeRecord(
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

/** Источник начисления */
@Serializable
internal class ChargeSourceRecord(
    val lotId: String,
    val name: String,
    val purchaseDate: String,
    val mode: String,
)

/** Начисление со связями */
@Serializable
internal class ChargeDetailRecord(
    val charge: ChargeRecord,
    val source: ChargeSourceRecord,
    val settlements: List<DebtSettlementRecord>,
    val offsets: List<DebtOffsetRecord>,
)

/** Погашение начисления */
@Serializable
internal class DebtSettlementRecord(
    val allocation: AllocationRecord,
    val operation: DebtOperationRecord,
)

/** Встречный зачет начисления */
@Serializable
internal class DebtOffsetRecord(
    val offset: OffsetRecord,
    val counterCharge: ChargeRecord,
    val counterSource: ChargeSourceRecord,
)

/** Распределение погашения */
@Serializable
internal class AllocationRecord(
    val id: String,
    val chargeId: String,
    val debtOperationId: String,
    val amountMinor: Long,
    val position: Int,
)

/** Подтвержденный взаимозачет */
@Serializable
internal class OffsetRecord(
    val id: String,
    val firstChargeId: String,
    val secondChargeId: String,
    val amountMinor: Long,
    val sequence: Long,
    val reversedByEventId: String?,
)

/** Долговой запрос */
@Serializable
internal class DebtOperationRecord(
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

/** Снимок долговой операции */
@Serializable
internal class DebtOperationResultRecord(
    val operation: DebtOperationRecord,
    val allocations: List<AllocationRecord>,
    val balance: DebtPairRecord,
    val asOf: String,
)

/** Предложение выкупа */
@Serializable
internal class BuyoutRecord(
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

/** Запись журнала */
@Serializable
internal class HistoryEventRecord(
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
    val details: HistoryDetailRecord,
)

/** Движение запаса на момент события */
@Serializable
internal class StockOperationRecord(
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

/** Снимки периодов движения */
@Serializable
@SerialName("STOCK")
internal class StockHistoryDetailsRecord(
    val operation: StockOperationRecord,
    val period: PeriodRecord,
    val targetPeriod: PeriodRecord?,
    val lotId: String,
    val name: String,
    val unit: String? = null,
) : HistoryDetailRecord

/** Снимки покупки в истории */
@Serializable
@SerialName("PURCHASE")
internal class PurchaseHistoryDetailsRecord(
    val purchase: PurchaseLotRecord,
    val previous: PurchaseLotRecord?,
) : HistoryDetailRecord

/** Снимок долгового запроса в истории */
@Serializable
@SerialName("DEBT")
internal class DebtHistoryDetailsRecord(
    val operation: DebtOperationRecord,
) : HistoryDetailRecord

/** Снимок выкупа в истории */
@Serializable
@SerialName("BUYOUT")
internal class BuyoutHistoryDetailsRecord(
    val buyout: BuyoutRecord,
) : HistoryDetailRecord

/** Событие группы без секретов */
@Serializable
@SerialName("GROUP")
internal class GroupHistoryDetailsRecord(
    val targetUserId: String?,
    val beforeRole: String?,
    val afterRole: String?,
    val name: String?,
) : HistoryDetailRecord
