package ru.ngknn.nibby.presentation.navigation

import kotlinx.serialization.Serializable
import ru.ngknn.nibby.domain.model.GroupId
import java.util.UUID

@Serializable internal data object RootGraph

@Serializable internal data object Bootstrap

@Serializable internal data object AuthGraph

@Serializable internal data object Login

@Serializable internal data object Register

@Serializable internal data object RequestPasswordReset

@Serializable internal data object GroupAccess

@Serializable internal data object CreateGroup

@Serializable internal data object JoinGroup

@Serializable internal data class GroupGraph(
    val groupId: String,
)

@Serializable internal data object Inventory

@Serializable internal data object History

@Serializable internal data object Debts

@Serializable internal data object GroupTab

@Serializable internal data class LotDetails(
    val groupId: String,
    val lotId: String,
    val consume: Boolean = false,
)

@Serializable internal data class AddPurchase(
    val groupId: String,
    val barcode: String? = null,
    val suggestedName: String? = null,
)

@Serializable internal data class ScanBarcode(
    val groupId: String,
)

@Serializable internal data object ResetPassword

@Serializable internal data object Profile

@Serializable internal data class GroupMemberRoute(
    val groupId: String,
    val userId: String,
)

@Serializable internal data class GroupInvitation(
    val groupId: String,
)

@Serializable internal data class ExitGroup(
    val groupId: String,
)

@Serializable internal data class HistoryDetailsRoute(
    val groupId: String,
    val eventId: String,
)

@Serializable internal data class DebtDetailsRoute(
    val groupId: String,
    val userId: String,
)

@Serializable internal data class DebtRequestsRoute(
    val groupId: String,
)

@Serializable internal data class DebtRequestRoute(
    val groupId: String,
    val requestId: String,
)

@Serializable internal data class BuyoutsRoute(
    val groupId: String,
)

@Serializable internal data class BuyoutRoute(
    val groupId: String,
    val requestId: String,
)

internal fun String.groupIdOrNull(): GroupId? = uuidOrNull()?.let(::GroupId)

internal fun String.uuidOrNull(): UUID? =
    runCatching { UUID.fromString(this) }.getOrNull()?.takeIf { it.toString().equals(this, ignoreCase = true) }
