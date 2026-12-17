package ru.ngknn.nibby.domain.model.history

import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.immutableList
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.StockMovement
import java.time.Instant
import java.util.UUID

/** Открытый вид события, сохраняющий строку сервера */
@JvmInline
value class HistoryKind(
    val value: String,
) {
    /** Известные события истории */
    companion object {
        val CREATE_GROUP = HistoryKind("CREATE_GROUP")
        val JOIN_GROUP = HistoryKind("JOIN_GROUP")
        val LEAVE_GROUP = HistoryKind("LEAVE_GROUP")
        val EXCLUDE_MEMBER = HistoryKind("EXCLUDE_MEMBER")
        val TRANSFER_ADMIN = HistoryKind("TRANSFER_ADMIN")
        val ROTATE_INVITATION = HistoryKind("ROTATE_INVITATION")
        val CREATE_PURCHASE = HistoryKind("CREATE_PURCHASE")
        val UPDATE_PURCHASE = HistoryKind("UPDATE_PURCHASE")
        val DELETE_PURCHASE = HistoryKind("DELETE_PURCHASE")
        val RECORD_CONSUMPTION = HistoryKind("RECORD_CONSUMPTION")
        val CANCEL_CONSUMPTION = HistoryKind("CANCEL_CONSUMPTION")
        val DISCARD = HistoryKind("DISCARD")
        val TAKE = HistoryKind("TAKE")
        val GIVE_TO_GROUP = HistoryKind("GIVE_TO_GROUP")
        val BUYOUT = HistoryKind("BUYOUT")
        val CREATE_DEBT_OPERATION = HistoryKind("CREATE_DEBT_OPERATION")
        val RESOLVE_DEBT_OPERATION = HistoryKind("RESOLVE_DEBT_OPERATION")
        val PROPOSE_BUYOUT = HistoryKind("PROPOSE_BUYOUT")
        val BUYOUT_ACCEPT = HistoryKind("BUYOUT_ACCEPT")
        val BUYOUT_REJECT = HistoryKind("BUYOUT_REJECT")
        val BUYOUT_MARK_PAID = HistoryKind("BUYOUT_MARK_PAID")
        val BUYOUT_REJECT_PAYMENT = HistoryKind("BUYOUT_REJECT_PAYMENT")
        val BUYOUT_CONFIRM_PAYMENT = HistoryKind("BUYOUT_CONFIRM_PAYMENT")
        val STALE_BUYOUT = HistoryKind("STALE_BUYOUT")
        val CANCEL_BUYOUT = HistoryKind("CANCEL_BUYOUT")
    }
}

/** Ссылка на ресурс события с открытым видом ресурса */
data class HistoryResourceRef(
    val type: String,
    val id: UUID,
)

/**
 * Типизированные подробности исторического снимка
 *
 * Новый [HistoryKind] сохраняется как строка при известной форме подробностей
 * Неизвестная или поврежденная форма подробностей при маппинге дает ошибку контракта
 */
sealed interface HistoryDetails {
    /** Движение и снимки периодов на его момент */
    data class Stock(
        val movement: StockMovement,
        val period: AccountingPeriod,
        val targetPeriod: AccountingPeriod?,
        val lotId: LotId,
        val name: String,
        val unit: ProductUnit? = null,
    ) : HistoryDetails {
        init {
            require(period.id == movement.periodId && period.lotId == lotId)
            val targetId =
                when (movement) {
                    is StockMovement.Disposition -> movement.targetPeriodId
                    is StockMovement.BuyoutTransfer -> movement.targetPeriodId
                    is StockMovement.Consumption, is StockMovement.Cancellation -> null
                }
            require(targetId == targetPeriod?.id)
            require(targetPeriod == null || targetPeriod.lotId == lotId)
        }
    }

    /** Снимки покупки после и до изменения */
    data class Purchase(
        val purchase: PurchaseLot,
        val previous: PurchaseLot?,
    ) : HistoryDetails {
        init {
            require(previous == null || (previous.id == purchase.id && previous.groupId == purchase.groupId))
        }
    }

    /** Состояние долговой операции на момент события */
    data class Debt(
        val operation: DebtOperation,
    ) : HistoryDetails

    /** Состояние выкупа на момент события */
    data class BuyoutDetails(
        val buyout: Buyout,
    ) : HistoryDetails

    /** Действие с группой или участником без секретов приглашения */
    data class GroupAction(
        val targetUserId: UserId? = null,
        val beforeRole: GroupRole? = null,
        val afterRole: GroupRole? = null,
        val name: String? = null,
    ) : HistoryDetails
}

/** Событие журнала в сохраненном сервером порядке */
@ConsistentCopyVisibility
data class HistoryEvent private constructor(
    val id: HistoryEventId,
    val actorUserId: UserId,
    val kind: HistoryKind,
    val sequence: Long,
    val resource: HistoryResourceRef,
    val quantity: Quantity?,
    val amount: MoneyMinor?,
    val beforeVersion: ResourceVersion?,
    val afterVersion: ResourceVersion?,
    val relatedIds: List<UUID>,
    val reason: String?,
    val createdAt: Instant,
    val details: HistoryDetails,
) {
    /** Фабрика исторического события */
    companion object {
        /** Копирует ссылки события и сохраняет исторические значения без пересчета */
        fun create(
            id: HistoryEventId,
            actorUserId: UserId,
            kind: HistoryKind,
            sequence: Long,
            resource: HistoryResourceRef,
            quantity: Quantity?,
            amount: MoneyMinor?,
            beforeVersion: ResourceVersion?,
            afterVersion: ResourceVersion?,
            relatedIds: List<UUID>,
            reason: String?,
            createdAt: Instant,
            details: HistoryDetails,
        ): HistoryEvent {
            require(sequence > 0)
            return HistoryEvent(
                id,
                actorUserId,
                kind,
                sequence,
                resource,
                quantity,
                amount,
                beforeVersion,
                afterVersion,
                immutableList(relatedIds),
                reason,
                createdAt,
                details,
            )
        }
    }
}

/** Фильтр истории с включительной границей from и исключительной to */
data class HistoryFilter(
    val lotId: LotId? = null,
    val kind: HistoryKind? = null,
    val actorUserId: UserId? = null,
    val from: Instant? = null,
    val to: Instant? = null,
)
