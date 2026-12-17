package ru.ngknn.nibby.data.local.mapper

import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.ngknn.nibby.data.local.model.AllocationRecord
import ru.ngknn.nibby.data.local.model.BuyoutHistoryDetailsRecord
import ru.ngknn.nibby.data.local.model.BuyoutRecord
import ru.ngknn.nibby.data.local.model.ChargeDetailRecord
import ru.ngknn.nibby.data.local.model.ChargeRecord
import ru.ngknn.nibby.data.local.model.ChargeSourceRecord
import ru.ngknn.nibby.data.local.model.DebtHistoryDetailsRecord
import ru.ngknn.nibby.data.local.model.DebtOffsetRecord
import ru.ngknn.nibby.data.local.model.DebtOperationRecord
import ru.ngknn.nibby.data.local.model.DebtOperationResultRecord
import ru.ngknn.nibby.data.local.model.DebtPairRecord
import ru.ngknn.nibby.data.local.model.DebtSettlementRecord
import ru.ngknn.nibby.data.local.model.GroupHistoryDetailsRecord
import ru.ngknn.nibby.data.local.model.GroupRecord
import ru.ngknn.nibby.data.local.model.HistoryDetailRecord
import ru.ngknn.nibby.data.local.model.HistoryEventRecord
import ru.ngknn.nibby.data.local.model.MembershipRecord
import ru.ngknn.nibby.data.local.model.OffsetRecord
import ru.ngknn.nibby.data.local.model.PeriodRecord
import ru.ngknn.nibby.data.local.model.PurchaseHistoryDetailsRecord
import ru.ngknn.nibby.data.local.model.PurchaseLotRecord
import ru.ngknn.nibby.data.local.model.SplitShareRecord
import ru.ngknn.nibby.data.local.model.StockHistoryDetailsRecord
import ru.ngknn.nibby.data.local.model.StockOperationRecord
import ru.ngknn.nibby.data.remote.dto.AllocationDto
import ru.ngknn.nibby.data.remote.dto.BuyoutDto
import ru.ngknn.nibby.data.remote.dto.BuyoutHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.ChargeDetailDto
import ru.ngknn.nibby.data.remote.dto.ChargeDto
import ru.ngknn.nibby.data.remote.dto.ChargeSourceDto
import ru.ngknn.nibby.data.remote.dto.DebtHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.DebtOffsetDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationResultDto
import ru.ngknn.nibby.data.remote.dto.DebtPairDto
import ru.ngknn.nibby.data.remote.dto.DebtSettlementDto
import ru.ngknn.nibby.data.remote.dto.GroupDto
import ru.ngknn.nibby.data.remote.dto.GroupHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.HistoryEventDto
import ru.ngknn.nibby.data.remote.dto.MembershipDto
import ru.ngknn.nibby.data.remote.dto.OffsetDto
import ru.ngknn.nibby.data.remote.dto.PeriodDto
import ru.ngknn.nibby.data.remote.dto.PurchaseHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.PurchaseLotDto
import ru.ngknn.nibby.data.remote.dto.SplitShareDto
import ru.ngknn.nibby.data.remote.dto.StockHistoryDetailsDto
import ru.ngknn.nibby.data.remote.dto.StockOperationDto
import ru.ngknn.nibby.data.remote.http.wireJson

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun GroupDto.toRecord(): GroupRecord =
    GroupRecord(
        id = id,
        name = name,
        currencyCode = currencyCode,
        myRole = myRole,
        createdAt = createdAt,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun GroupRecord.toDto(): GroupDto =
    GroupDto(
        id = id,
        name = name,
        currencyCode = currencyCode,
        myRole = myRole,
        createdAt = createdAt,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun MembershipDto.toRecord(): MembershipRecord =
    MembershipRecord(
        id = id,
        groupId = groupId,
        userId = userId,
        displayName = displayName,
        role = role,
        state = state,
        joinedAt = joinedAt,
        endedAt = endedAt,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun MembershipRecord.toDto(): MembershipDto =
    MembershipDto(
        id = id,
        groupId = groupId,
        userId = userId,
        displayName = displayName,
        role = role,
        state = state,
        joinedAt = joinedAt,
        endedAt = endedAt,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun PurchaseLotDto.toRecord(): PurchaseLotRecord =
    PurchaseLotRecord(
        id = id,
        groupId = groupId,
        name = name,
        unit = unit,
        barcode = barcode,
        initialQuantity = initialQuantity,
        initialCostMinor = initialCostMinor,
        purchaseDate = purchaseDate,
        payerUserId = payerUserId,
        authorUserId = authorUserId,
        state = state,
        version = version,
        currentPeriod = currentPeriod?.toRecord(),
        createdAt = createdAt,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun PurchaseLotRecord.toDto(): PurchaseLotDto =
    PurchaseLotDto(
        id = id,
        groupId = groupId,
        name = name,
        unit = unit,
        barcode = barcode,
        initialQuantity = initialQuantity,
        initialCostMinor = initialCostMinor,
        purchaseDate = purchaseDate,
        payerUserId = payerUserId,
        authorUserId = authorUserId,
        state = state,
        version = version,
        currentPeriod = currentPeriod?.toDto(),
        createdAt = createdAt,
    )

private fun PeriodDto.toRecord(): PeriodRecord =
    PeriodRecord(
        id = id,
        lotId = lotId,
        ownerKind = ownerKind,
        ownerUserId = ownerUserId,
        mode = mode,
        baseQuantity = baseQuantity,
        baseCostMinor = baseCostMinor,
        remainingQuantity = remainingQuantity,
        remainingCostMinor = remainingCostMinor,
        state = state,
        openedAt = openedAt,
        closedAt = closedAt,
        shares = shares.map { it.toRecord() },
    )

private fun PeriodRecord.toDto(): PeriodDto =
    PeriodDto(
        id = id,
        lotId = lotId,
        ownerKind = ownerKind,
        ownerUserId = ownerUserId,
        mode = mode,
        baseQuantity = baseQuantity,
        baseCostMinor = baseCostMinor,
        remainingQuantity = remainingQuantity,
        remainingCostMinor = remainingCostMinor,
        state = state,
        openedAt = openedAt,
        closedAt = closedAt,
        shares = shares.map { it.toDto() },
    )

private fun SplitShareDto.toRecord(): SplitShareRecord =
    SplitShareRecord(
        userId = userId,
        amountMinor = amountMinor,
        roundingOrder = roundingOrder,
    )

private fun SplitShareRecord.toDto(): SplitShareDto =
    SplitShareDto(
        userId = userId,
        amountMinor = amountMinor,
        roundingOrder = roundingOrder,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun DebtPairDto.toRecord(): DebtPairRecord =
    DebtPairRecord(
        firstUserId = firstUserId,
        secondUserId = secondUserId,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        amountMinor = amountMinor,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun DebtPairRecord.toDto(): DebtPairDto =
    DebtPairDto(
        firstUserId = firstUserId,
        secondUserId = secondUserId,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        amountMinor = amountMinor,
    )

private fun ChargeDto.toRecord(): ChargeRecord =
    ChargeRecord(
        id = id,
        periodId = periodId,
        consumptionId = consumptionId,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        amountMinor = amountMinor,
        settledMinor = settledMinor,
        offsetMinor = offsetMinor,
        outstandingMinor = outstandingMinor,
        sequence = sequence,
        voided = voided,
        createdAt = createdAt,
    )

private fun ChargeRecord.toDto(): ChargeDto =
    ChargeDto(
        id = id,
        periodId = periodId,
        consumptionId = consumptionId,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        amountMinor = amountMinor,
        settledMinor = settledMinor,
        offsetMinor = offsetMinor,
        outstandingMinor = outstandingMinor,
        sequence = sequence,
        voided = voided,
        createdAt = createdAt,
    )

private fun ChargeSourceDto.toRecord(): ChargeSourceRecord =
    ChargeSourceRecord(
        lotId = lotId,
        name = name,
        purchaseDate = purchaseDate,
        mode = mode,
    )

private fun ChargeSourceRecord.toDto(): ChargeSourceDto =
    ChargeSourceDto(
        lotId = lotId,
        name = name,
        purchaseDate = purchaseDate,
        mode = mode,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun ChargeDetailDto.toRecord(): ChargeDetailRecord =
    ChargeDetailRecord(
        charge = charge.toRecord(),
        source = source.toRecord(),
        settlements = settlements.map { it.toRecord() },
        offsets = offsets.map { it.toRecord() },
    )

/** Возвращает поля для повторной доменной проверки */
internal fun ChargeDetailRecord.toDto(): ChargeDetailDto =
    ChargeDetailDto(
        charge = charge.toDto(),
        source = source.toDto(),
        settlements = settlements.map { it.toDto() },
        offsets = offsets.map { it.toDto() },
    )

private fun DebtSettlementDto.toRecord(): DebtSettlementRecord =
    DebtSettlementRecord(
        allocation = allocation.toRecord(),
        operation = operation.toRecord(),
    )

private fun DebtSettlementRecord.toDto(): DebtSettlementDto =
    DebtSettlementDto(
        allocation = allocation.toDto(),
        operation = operation.toDto(),
    )

private fun DebtOffsetDto.toRecord(): DebtOffsetRecord =
    DebtOffsetRecord(
        offset = offset.toRecord(),
        counterCharge = counterCharge.toRecord(),
        counterSource = counterSource.toRecord(),
    )

private fun DebtOffsetRecord.toDto(): DebtOffsetDto =
    DebtOffsetDto(
        offset = offset.toDto(),
        counterCharge = counterCharge.toDto(),
        counterSource = counterSource.toDto(),
    )

private fun AllocationDto.toRecord(): AllocationRecord =
    AllocationRecord(
        id = id,
        chargeId = chargeId,
        debtOperationId = debtOperationId,
        amountMinor = amountMinor,
        position = position,
    )

private fun AllocationRecord.toDto(): AllocationDto =
    AllocationDto(
        id = id,
        chargeId = chargeId,
        debtOperationId = debtOperationId,
        amountMinor = amountMinor,
        position = position,
    )

private fun OffsetDto.toRecord(): OffsetRecord =
    OffsetRecord(
        id = id,
        firstChargeId = firstChargeId,
        secondChargeId = secondChargeId,
        amountMinor = amountMinor,
        sequence = sequence,
        reversedByEventId = reversedByEventId,
    )

private fun OffsetRecord.toDto(): OffsetDto =
    OffsetDto(
        id = id,
        firstChargeId = firstChargeId,
        secondChargeId = secondChargeId,
        amountMinor = amountMinor,
        sequence = sequence,
        reversedByEventId = reversedByEventId,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun DebtOperationDto.toRecord(): DebtOperationRecord =
    DebtOperationRecord(
        id = id,
        groupId = groupId,
        kind = kind,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        initiatorUserId = initiatorUserId,
        amountMinor = amountMinor,
        state = state,
        version = version,
        createdAt = createdAt,
        resolvedAt = resolvedAt,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun DebtOperationRecord.toDto(): DebtOperationDto =
    DebtOperationDto(
        id = id,
        groupId = groupId,
        kind = kind,
        debtorUserId = debtorUserId,
        creditorUserId = creditorUserId,
        initiatorUserId = initiatorUserId,
        amountMinor = amountMinor,
        state = state,
        version = version,
        createdAt = createdAt,
        resolvedAt = resolvedAt,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun DebtOperationResultDto.toRecord(): DebtOperationResultRecord =
    DebtOperationResultRecord(
        operation = operation.toRecord(),
        allocations = allocations.map { it.toRecord() },
        balance = balance.toRecord(),
        asOf = asOf,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun DebtOperationResultRecord.toDto(): DebtOperationResultDto =
    DebtOperationResultDto(
        operation = operation.toDto(),
        allocations = allocations.map { it.toDto() },
        balance = balance.toDto(),
        asOf = asOf,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun BuyoutDto.toRecord(): BuyoutRecord =
    BuyoutRecord(
        id = id,
        groupId = groupId,
        sourcePeriodId = sourcePeriodId,
        sellerUserId = sellerUserId,
        buyerUserId = buyerUserId,
        agreedQuantity = agreedQuantity,
        priceMinor = priceMinor,
        newMode = newMode,
        participantUserIds = participantUserIds,
        state = state,
        version = version,
        transferId = transferId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        productName = productName,
        productUnit = productUnit,
    )

/** Возвращает поля для повторной доменной проверки */
internal fun BuyoutRecord.toDto(): BuyoutDto =
    BuyoutDto(
        id = id,
        groupId = groupId,
        sourcePeriodId = sourcePeriodId,
        sellerUserId = sellerUserId,
        buyerUserId = buyerUserId,
        agreedQuantity = agreedQuantity,
        priceMinor = priceMinor,
        newMode = newMode,
        participantUserIds = participantUserIds,
        state = state,
        version = version,
        transferId = transferId,
        createdAt = createdAt,
        updatedAt = updatedAt,
        productName = productName,
        productUnit = productUnit,
    )

/** Фиксирует проверенные поля ответа в локальном формате */
internal fun HistoryEventDto.toRecord(): HistoryEventRecord =
    HistoryEventRecord(
        id = id,
        actorUserId = actorUserId,
        kind = kind,
        sequence = sequence,
        resourceType = resourceType,
        resourceId = resourceId,
        quantity = quantity,
        amountMinor = amountMinor,
        beforeVersion = beforeVersion,
        afterVersion = afterVersion,
        relatedIds = relatedIds,
        reason = reason,
        createdAt = createdAt,
        details = historyDetails(),
    )

/** Возвращает поля для повторной доменной проверки */
internal fun HistoryEventRecord.toDto(): HistoryEventDto =
    HistoryEventDto(
        id = id,
        actorUserId = actorUserId,
        kind = kind,
        sequence = sequence,
        resourceType = resourceType,
        resourceId = resourceId,
        quantity = quantity,
        amountMinor = amountMinor,
        beforeVersion = beforeVersion,
        afterVersion = afterVersion,
        relatedIds = relatedIds,
        reason = reason,
        createdAt = createdAt,
        details = details.toWire(),
    )

private fun StockOperationDto.toRecord(): StockOperationRecord =
    StockOperationRecord(
        id = id,
        periodId = periodId,
        kind = kind,
        authorUserId = authorUserId,
        quantity = quantity,
        costMinor = costMinor,
        reason = reason,
        cancelOfId = cancelOfId,
        targetPeriodId = targetPeriodId,
        buyoutId = buyoutId,
        cancellationId = cancellationId,
        createdAt = createdAt,
    )

private fun StockOperationRecord.toDto(): StockOperationDto =
    StockOperationDto(
        id = id,
        periodId = periodId,
        kind = kind,
        authorUserId = authorUserId,
        quantity = quantity,
        costMinor = costMinor,
        reason = reason,
        cancelOfId = cancelOfId,
        targetPeriodId = targetPeriodId,
        buyoutId = buyoutId,
        cancellationId = cancellationId,
        createdAt = createdAt,
    )

private fun StockHistoryDetailsDto.toRecord(): StockHistoryDetailsRecord =
    StockHistoryDetailsRecord(
        operation = operation.toRecord(),
        period = period.toRecord(),
        targetPeriod = targetPeriod?.toRecord(),
        lotId = lotId,
        name = name,
        unit = unit,
    )

private fun StockHistoryDetailsRecord.toDto(): StockHistoryDetailsDto =
    StockHistoryDetailsDto(
        type = "STOCK",
        operation = operation.toDto(),
        period = period.toDto(),
        targetPeriod = targetPeriod?.toDto(),
        lotId = lotId,
        name = name,
        unit = unit,
    )

private fun PurchaseHistoryDetailsDto.toRecord(): PurchaseHistoryDetailsRecord =
    PurchaseHistoryDetailsRecord(
        purchase = purchase.toRecord(),
        previous = previous?.toRecord(),
    )

private fun PurchaseHistoryDetailsRecord.toDto(): PurchaseHistoryDetailsDto =
    PurchaseHistoryDetailsDto(
        type = "PURCHASE",
        purchase = purchase.toDto(),
        previous = previous?.toDto(),
    )

private fun DebtHistoryDetailsDto.toRecord(): DebtHistoryDetailsRecord =
    DebtHistoryDetailsRecord(
        operation = operation.toRecord(),
    )

private fun DebtHistoryDetailsRecord.toDto(): DebtHistoryDetailsDto =
    DebtHistoryDetailsDto(
        type = "DEBT",
        operation = operation.toDto(),
    )

private fun BuyoutHistoryDetailsDto.toRecord(): BuyoutHistoryDetailsRecord =
    BuyoutHistoryDetailsRecord(
        buyout = buyout.toRecord(),
    )

private fun BuyoutHistoryDetailsRecord.toDto(): BuyoutHistoryDetailsDto =
    BuyoutHistoryDetailsDto(
        type = "BUYOUT",
        buyout = buyout.toDto(),
    )

private fun GroupHistoryDetailsDto.toRecord(): GroupHistoryDetailsRecord =
    GroupHistoryDetailsRecord(
        targetUserId = targetUserId,
        beforeRole = beforeRole,
        afterRole = afterRole,
        name = name,
    )

private fun GroupHistoryDetailsRecord.toDto(): GroupHistoryDetailsDto =
    GroupHistoryDetailsDto(
        type = "GROUP",
        targetUserId = targetUserId,
        beforeRole = beforeRole,
        afterRole = afterRole,
        name = name,
    )

private fun HistoryEventDto.historyDetails(): HistoryDetailRecord =
    when (details["type"]?.jsonPrimitive?.content) {
        "STOCK" -> wireJson.decodeFromJsonElement<StockHistoryDetailsDto>(details).toRecord()
        "PURCHASE" -> wireJson.decodeFromJsonElement<PurchaseHistoryDetailsDto>(details).toRecord()
        "DEBT" -> wireJson.decodeFromJsonElement<DebtHistoryDetailsDto>(details).toRecord()
        "BUYOUT" -> wireJson.decodeFromJsonElement<BuyoutHistoryDetailsDto>(details).toRecord()
        "GROUP" -> wireJson.decodeFromJsonElement<GroupHistoryDetailsDto>(details).toRecord()
        else -> throw IllegalArgumentException()
    }

private fun HistoryDetailRecord.toWire() =
    when (this) {
        is StockHistoryDetailsRecord -> wireJson.encodeToJsonElement(toDto()).jsonObject
        is PurchaseHistoryDetailsRecord -> wireJson.encodeToJsonElement(toDto()).jsonObject
        is DebtHistoryDetailsRecord -> wireJson.encodeToJsonElement(toDto()).jsonObject
        is BuyoutHistoryDetailsRecord -> wireJson.encodeToJsonElement(toDto()).jsonObject
        is GroupHistoryDetailsRecord -> wireJson.encodeToJsonElement(toDto()).jsonObject
    }
