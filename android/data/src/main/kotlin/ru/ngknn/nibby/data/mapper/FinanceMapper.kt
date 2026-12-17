package ru.ngknn.nibby.data.mapper

import ru.ngknn.nibby.data.remote.dto.AllocationDto
import ru.ngknn.nibby.data.remote.dto.BuyoutCreateDto
import ru.ngknn.nibby.data.remote.dto.BuyoutDto
import ru.ngknn.nibby.data.remote.dto.BuyoutResultDto
import ru.ngknn.nibby.data.remote.dto.ChargeDto
import ru.ngknn.nibby.data.remote.dto.ChargeSourceDto
import ru.ngknn.nibby.data.remote.dto.DebtDetailsDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationResultDto
import ru.ngknn.nibby.data.remote.dto.DebtPairDto
import ru.ngknn.nibby.data.remote.dto.OffsetDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.domain.model.AllocationId
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.DebtOperationId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.HistoryEventId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.ProductUnit
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.buyout.Buyout
import ru.ngknn.nibby.domain.model.buyout.BuyoutProposal
import ru.ngknn.nibby.domain.model.buyout.BuyoutResult
import ru.ngknn.nibby.domain.model.buyout.BuyoutTransferDetails
import ru.ngknn.nibby.domain.model.finance.Charge
import ru.ngknn.nibby.domain.model.finance.ChargeDetail
import ru.ngknn.nibby.domain.model.finance.ChargeSource
import ru.ngknn.nibby.domain.model.finance.DebtDetails
import ru.ngknn.nibby.domain.model.finance.DebtOffset
import ru.ngknn.nibby.domain.model.finance.DebtOperation
import ru.ngknn.nibby.domain.model.finance.DebtOperationResult
import ru.ngknn.nibby.domain.model.finance.DebtPair
import ru.ngknn.nibby.domain.model.finance.DebtSettlement
import ru.ngknn.nibby.domain.model.finance.Offset
import ru.ngknn.nibby.domain.model.finance.SettlementAllocation
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.TransferLink
import java.time.Instant
import java.time.LocalDate

/** Отображает начисление с подтвержденными денежными значениями */
internal fun ChargeDto.toDomain(): Charge =
    Charge(
        ChargeId(id.uuid()),
        PeriodId(periodId.uuid()),
        consumptionId?.uuid()?.let(::StockOperationId),
        UserId(debtorUserId.uuid()),
        UserId(creditorUserId.uuid()),
        MoneyMinor(amountMinor),
        MoneyMinor(settledMinor),
        MoneyMinor(offsetMinor),
        MoneyMinor(outstandingMinor),
        sequence,
        voided,
        Instant.parse(createdAt),
    )

/** Сохраняет направление и сумму баланса пары */
internal fun DebtPairDto.toDomain(): DebtPair =
    DebtPair.create(
        UserId(firstUserId.uuid()),
        UserId(secondUserId.uuid()),
        debtorUserId?.uuid()?.let(::UserId),
        creditorUserId?.uuid()?.let(::UserId),
        MoneyMinor(amountMinor),
    )

/** Сохраняет подтвержденные условия и статус запроса */
internal fun DebtOperationDto.toDomain(): DebtOperation =
    DebtOperation.create(
        DebtOperationId(id.uuid()),
        GroupId(groupId.uuid()),
        enumValueOf(kind),
        UserId(debtorUserId.uuid()),
        UserId(creditorUserId.uuid()),
        UserId(initiatorUserId.uuid()),
        MoneyMinor(amountMinor),
        enumValueOf(state),
        ResourceVersion(version),
        Instant.parse(createdAt),
        resolvedAt?.let(Instant::parse),
    )

/** Сохраняет порядок распределений сервера */
internal fun DebtOperationResultDto.toDomain(): DebtOperationResult =
    DebtOperationResult.create(operation.toDomain(), allocations.map { it.toDomain() }, balance.toDomain(), Instant.parse(asOf))

/** Маппит страницу начислений вместе с балансом всей пары */
internal fun DebtDetailsDto.toDomain(page: PageRequest): DebtDetails =
    DebtDetails(
        balance.toDomain(),
        PageDto(items, nextOffset, asOf).toDomain(page) {
            ChargeDetail.create(
                it.charge.toDomain(),
                it.source.toDomain(),
                it.settlements.map { link -> DebtSettlement(link.allocation.toDomain(), link.operation.toDomain()) },
                it.offsets.map { link -> DebtOffset(link.offset.toDomain(), link.counterCharge.toDomain(), link.counterSource.toDomain()) },
            )
        },
    )

private fun ChargeSourceDto.toDomain(): ChargeSource =
    ChargeSource(LotId(lotId.uuid()), name, LocalDate.parse(purchaseDate), enumValueOf(mode))

private fun AllocationDto.toDomain(): SettlementAllocation =
    SettlementAllocation(
        AllocationId(id.uuid()),
        ChargeId(chargeId.uuid()),
        DebtOperationId(debtOperationId.uuid()),
        MoneyMinor(amountMinor),
        position,
    )

private fun OffsetDto.toDomain(): Offset =
    Offset(
        OffsetId(id.uuid()),
        ChargeId(firstChargeId.uuid()),
        ChargeId(secondChargeId.uuid()),
        MoneyMinor(amountMinor),
        sequence,
        reversedByEventId?.uuid()?.let(::HistoryEventId),
    )

/** Преобразует предложение выкупа и выбранный режим остатка */
internal fun BuyoutDto.toDomain(): Buyout {
    val mode = SplitMode.valueOf(newMode)
    require((mode == SplitMode.EQUAL) == participantUserIds.isNotEmpty())
    val split =
        when (mode) {
            SplitMode.PERSONAL -> SplitSelection.Personal
            SplitMode.BY_CONSUMPTION -> SplitSelection.ByConsumption
            SplitMode.EQUAL -> SplitSelection.Equal.create(participantUserIds.map { UserId(it.uuid()) })
        }
    return Buyout.create(
        BuyoutId(id.uuid()),
        GroupId(groupId.uuid()),
        PeriodId(sourcePeriodId.uuid()),
        UserId(sellerUserId.uuid()),
        UserId(buyerUserId.uuid()),
        Quantity(agreedQuantity),
        MoneyMinor(priceMinor),
        split,
        enumValueOf(state),
        ResourceVersion(version),
        transferId?.uuid()?.let(::StockOperationId),
        Instant.parse(createdAt),
        Instant.parse(updatedAt),
        productName,
        productUnit?.let(ProductUnit::valueOf),
    )
}

/** Преобразует полный результат действия и данные завершенной передачи */
internal fun BuyoutResultDto.toDomain(): BuyoutResult =
    BuyoutResult(
        buyout.toDomain(),
        transfer?.let {
            require(it.kind == "BUYOUT")
            BuyoutTransferDetails(
                TransferLink(StockOperationId(it.id.uuid()), PeriodId(it.sourcePeriodId.uuid()), PeriodId(it.targetPeriodId.uuid())),
                BuyoutId(requireNotNull(it.buyoutId).uuid()),
                Quantity(it.quantity),
                MoneyMinor(it.sourceCostMinor),
                MoneyMinor(it.priceMinor),
                Instant.parse(it.createdAt),
            )
        },
        period?.toDomain(),
        Instant.parse(asOf),
    )

/** Фиксирует условия предложения для выбранного остатка и владельца */
internal fun BuyoutProposal.toDto(): BuyoutCreateDto =
    BuyoutCreateDto(
        sourcePeriodId.value.toString(),
        expectedOwnerUserId.value.toString(),
        expectedRemainingQuantity.value,
        price.value,
        newSplit.mode.name,
        newSplit.participants,
    )
