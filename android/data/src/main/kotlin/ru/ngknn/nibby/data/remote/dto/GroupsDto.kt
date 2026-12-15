package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Поля группы, членства или приглашения */
@Serializable
internal class GroupDto(
    val id: String,
    val name: String,
    val currencyCode: String,
    val myRole: String,
    val createdAt: String,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class GroupDetailsDto(
    val id: String,
    val name: String,
    val currencyCode: String,
    val myRole: String,
    val createdAt: String,
    val invitationCode: String?,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class MembershipDto(
    val id: String,
    val groupId: String,
    val userId: String,
    val displayName: String,
    val role: String,
    val state: String,
    val joinedAt: String,
    val endedAt: String?,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class InvitationDto(
    val code: String,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class GroupCreateDto(
    val name: String,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class JoinRequestDto(
    val code: String,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class AdminTransferDto(
    val targetUserId: String,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class ExitConditionsDto(
    val canLeave: Boolean,
    val debtPairs: List<DebtPairDto>,
    val ownedRemainders: List<InventoryBlockerDto>,
    val adminTransferRequired: Boolean,
    val pendingRequests: Long,
)

/** Поля группы, членства или приглашения */
@Serializable
internal class InventoryBlockerDto(
    val lotId: String,
    val periodId: String,
    val ownerUserId: String?,
    val remainingQuantity: Long,
    val ownerKind: String,
)
