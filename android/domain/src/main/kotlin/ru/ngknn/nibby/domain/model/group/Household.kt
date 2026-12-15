package ru.ngknn.nibby.domain.model.group

import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.immutableList
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import java.time.Instant

/** Роль участника в группе */
enum class GroupRole { ADMIN, MEMBER }

/** Состояние отдельного членства */
enum class MembershipState { ACTIVE, LEFT, EXCLUDED }

/** Сводка группы с ролью текущего участника */
data class Group(
    val id: GroupId,
    val name: String,
    val currencyCode: String,
    val myRole: GroupRole,
    val createdAt: Instant,
)

/** Сводка группы и код, доступный администратору при подтвержденном чтении */
@ConsistentCopyVisibility
data class GroupDetails private constructor(
    val group: Group,
    val invitationCode: InvitationCode?,
) {
    /** Фабрика проверенного снимка группы */
    companion object {
        /** Принимает код только для администратора, а кешируемую сводку создает без кода */
        fun create(
            group: Group,
            invitationCode: InvitationCode? = null,
        ): GroupDetails {
            require(invitationCode == null || group.myRole == GroupRole.ADMIN)
            return GroupDetails(group, invitationCode)
        }
    }
}

/** Историческая или действующая запись членства */
@ConsistentCopyVisibility
data class Membership private constructor(
    val id: MembershipId,
    val groupId: GroupId,
    val userId: UserId,
    val displayName: String,
    val role: GroupRole,
    val state: MembershipState,
    val joinedAt: Instant,
    val endedAt: Instant?,
) {
    /** Фабрика проверенного членства */
    companion object {
        /** Проверяет согласованность статуса и дат членства */
        fun create(
            id: MembershipId,
            groupId: GroupId,
            userId: UserId,
            displayName: String,
            role: GroupRole,
            state: MembershipState,
            joinedAt: Instant,
            endedAt: Instant?,
        ): Membership {
            require((state == MembershipState.ACTIVE) == (endedAt == null))
            require(endedAt == null || endedAt >= joinedAt)
            return Membership(id, groupId, userId, displayName, role, state, joinedAt, endedAt)
        }
    }
}

/** Активная группа текущего аккаунта */
sealed interface ActiveGroup {
    /** Группа пока не выбрана или прежний доступ уже закрыт */
    data object None : ActiveGroup

    /** Группа с ранее подтвержденным членством */
    data class Selected(
        val groupId: GroupId,
    ) : ActiveGroup
}

/** Остаток, который сервер требует урегулировать перед выходом */
data class InventoryBlocker(
    val lotId: LotId,
    val periodId: PeriodId,
    val ownerKind: OwnerKind,
    val ownerUserId: UserId?,
    val remainingQuantity: Quantity,
) {
    init {
        require((ownerKind == OwnerKind.USER) == (ownerUserId != null))
        require(remainingQuantity.value > 0)
    }
}

/** Серверный снимок условий выхода текущего участника */
@ConsistentCopyVisibility
data class ExitConditions private constructor(
    val canLeave: Boolean,
    val debtPairs: List<DebtPair>,
    val ownedRemainders: List<InventoryBlocker>,
    val adminTransferRequired: Boolean,
    val pendingRequests: Long,
) {
    /** Фабрика снимка блокировок */
    companion object {
        /** Сохраняет серверное решение и копирует списки блокировок */
        fun create(
            canLeave: Boolean,
            debtPairs: List<DebtPair>,
            ownedRemainders: List<InventoryBlocker>,
            adminTransferRequired: Boolean,
            pendingRequests: Long,
        ): ExitConditions {
            require(pendingRequests >= 0)
            return ExitConditions(
                canLeave,
                immutableList(debtPairs),
                immutableList(ownedRemainders),
                adminTransferRequired,
                pendingRequests,
            )
        }
    }
}
