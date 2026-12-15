package ru.ngknn.nibby.data.mapper

import ru.ngknn.nibby.data.remote.dto.CatalogProductDto
import ru.ngknn.nibby.data.remote.dto.ExitConditionsDto
import ru.ngknn.nibby.data.remote.dto.GroupDetailsDto
import ru.ngknn.nibby.data.remote.dto.GroupDto
import ru.ngknn.nibby.data.remote.dto.MembershipDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.dto.UserDto
import ru.ngknn.nibby.data.remote.http.parseTraceId
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.InvitationCode
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MembershipId
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.User
import ru.ngknn.nibby.domain.model.catalog.CatalogProduct
import ru.ngknn.nibby.domain.model.catalog.CatalogSource
import ru.ngknn.nibby.domain.model.group.ExitConditions
import ru.ngknn.nibby.domain.model.group.Group
import ru.ngknn.nibby.domain.model.group.GroupDetails
import ru.ngknn.nibby.domain.model.group.GroupRole
import ru.ngknn.nibby.domain.model.group.InventoryBlocker
import ru.ngknn.nibby.domain.model.group.Membership
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import java.time.Instant
import java.util.UUID

/** Проверяет UUID до создания доменного идентификатора */
internal fun String.uuid(): UUID = requireNotNull(parseTraceId(this))

/** Сохраняет подтвержденный профиль */
internal fun UserDto.toDomain(): User = User(UserId(id.uuid()), displayName, email)

/** Преобразует сводку группы */
internal fun GroupDto.toDomain(): Group = Group(GroupId(id.uuid()), name, currencyCode, GroupRole.valueOf(myRole), Instant.parse(createdAt))

/** Проверяет роль получателя кода */
internal fun GroupDetailsDto.toDomain(): GroupDetails =
    GroupDetails.create(GroupDto(id, name, currencyCode, myRole, createdAt).toDomain(), invitationCode?.let(::InvitationCode))

/** Преобразует отдельное членство */
internal fun MembershipDto.toDomain(): Membership =
    Membership.create(
        MembershipId(id.uuid()),
        GroupId(groupId.uuid()),
        UserId(userId.uuid()),
        displayName,
        enumValueOf(role),
        enumValueOf(state),
        Instant.parse(joinedAt),
        endedAt?.let(Instant::parse),
    )

/** Сохраняет актуальные причины, мешающие выходу */
internal fun ExitConditionsDto.toDomain(): ExitConditions =
    ExitConditions.create(
        canLeave,
        debtPairs.map { it.toDomain() },
        ownedRemainders.map {
            InventoryBlocker(
                LotId(it.lotId.uuid()),
                PeriodId(it.periodId.uuid()),
                OwnerKind.valueOf(it.ownerKind),
                it.ownerUserId?.uuid()?.let(::UserId),
                Quantity(it.remainingQuantity),
            )
        },
        adminTransferRequired,
        pendingRequests,
    )

/** Сохраняет строковый штрихкод и время получения подсказки */
internal fun CatalogProductDto.toDomain(): CatalogProduct =
    CatalogProduct(Barcode(barcode), name, CatalogSource.valueOf(source), Instant.parse(fetchedAt))

/** Проверяет параметры страницы и сохраняет серверный порядок */
internal fun <D, T> PageDto<D>.toDomain(
    request: PageRequest,
    map: (D) -> T,
): Page<T> {
    require(items.size <= request.limit)
    require(nextOffset == null || (nextOffset > request.offset && items.isNotEmpty()))
    return Page.create(items.map(map), nextOffset, Instant.parse(asOf))
}
