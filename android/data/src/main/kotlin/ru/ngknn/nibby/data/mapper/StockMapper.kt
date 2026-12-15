package ru.ngknn.nibby.data.mapper

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import ru.ngknn.nibby.data.remote.dto.CancellationResultDto
import ru.ngknn.nibby.data.remote.dto.ConsumedResultDto
import ru.ngknn.nibby.data.remote.dto.DispositionCreateDto
import ru.ngknn.nibby.data.remote.dto.DispositionResultDto
import ru.ngknn.nibby.data.remote.dto.PeriodDto
import ru.ngknn.nibby.data.remote.dto.PurchaseCreateDto
import ru.ngknn.nibby.data.remote.dto.PurchaseFinancialChangeDto
import ru.ngknn.nibby.data.remote.dto.PurchaseLotDto
import ru.ngknn.nibby.data.remote.dto.StockOperationDto
import ru.ngknn.nibby.data.remote.http.wireJson
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.BuyoutId
import ru.ngknn.nibby.domain.model.ChargeId
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.OffsetId
import ru.ngknn.nibby.domain.model.PeriodId
import ru.ngknn.nibby.domain.model.Quantity
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.StockOperationId
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.stock.AccountingPeriod
import ru.ngknn.nibby.domain.model.stock.BarcodeChange
import ru.ngknn.nibby.domain.model.stock.CancellationResult
import ru.ngknn.nibby.domain.model.stock.ConsumptionResult
import ru.ngknn.nibby.domain.model.stock.DispositionAction
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.DispositionKind
import ru.ngknn.nibby.domain.model.stock.DispositionResult
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.OwnerKind
import ru.ngknn.nibby.domain.model.stock.Ownership
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.SplitMode
import ru.ngknn.nibby.domain.model.stock.SplitSelection
import ru.ngknn.nibby.domain.model.stock.SplitShare
import ru.ngknn.nibby.domain.model.stock.StockMovement
import ru.ngknn.nibby.domain.model.stock.TransferLink
import java.time.Instant
import java.time.LocalDate

/** Преобразует партию с подтвержденным текущим периодом */
internal fun PurchaseLotDto.toDomain(): PurchaseLot =
    PurchaseLot.create(
        id = LotId(id.uuid()),
        groupId = GroupId(groupId.uuid()),
        name = name,
        unit = enumValueOf(unit),
        barcode = barcode?.let(::Barcode),
        initialQuantity = Quantity(initialQuantity),
        initialCost = MoneyMinor(initialCostMinor),
        purchaseDate = LocalDate.parse(purchaseDate),
        payerUserId = UserId(payerUserId.uuid()),
        authorUserId = UserId(authorUserId.uuid()),
        state = enumValueOf(state),
        version = ResourceVersion(version),
        currentPeriod = currentPeriod?.toDomain(),
        createdAt = Instant.parse(createdAt),
    )

/** Сохраняет остаток, владельца и исходный порядок долей */
internal fun PeriodDto.toDomain(): AccountingPeriod {
    val ownership =
        when (OwnerKind.valueOf(ownerKind)) {
            OwnerKind.GROUP -> {
                require(ownerUserId == null && mode == null && shares.isEmpty())
                Ownership.Group
            }

            OwnerKind.USER -> {
                Ownership.User.create(
                    UserId(requireNotNull(ownerUserId).uuid()),
                    SplitMode.valueOf(requireNotNull(mode)),
                    shares.map { SplitShare(UserId(it.userId.uuid()), MoneyMinor(it.amountMinor), it.roundingOrder) },
                )
            }
        }
    return AccountingPeriod.create(
        PeriodId(id.uuid()),
        LotId(lotId.uuid()),
        ownership,
        Quantity(baseQuantity),
        MoneyMinor(baseCostMinor),
        Quantity(remainingQuantity),
        MoneyMinor(remainingCostMinor),
        enumValueOf(state),
        Instant.parse(openedAt),
        closedAt?.let(Instant::parse),
    )
}

/** Преобразует квитанцию потребления с серверной стоимостью */
internal fun ConsumedResultDto.toDomain(): ConsumptionResult =
    ConsumptionResult.create(
        StockMovement.Consumption(
            StockOperationId(consumption.id.uuid()),
            PeriodId(consumption.periodId.uuid()),
            UserId(consumption.authorUserId.uuid()),
            Quantity(consumption.quantity),
            MoneyMinor(consumption.costMinor),
            Instant.parse(consumption.createdAt),
            consumption.cancellationId?.uuid()?.let(::StockOperationId),
        ),
        period.toDomain(),
        charges.map { it.toDomain() },
        Instant.parse(asOf),
    )

/** Преобразует отмену с идентификатором периода из квитанции */
internal fun CancellationResultDto.toDomain(): CancellationResult =
    CancellationResult.create(
        StockMovement.Cancellation(
            StockOperationId(cancellation.id.uuid()),
            PeriodId(period.id.uuid()),
            UserId(cancellation.authorUserId.uuid()),
            Quantity(cancellation.quantity),
            MoneyMinor(cancellation.costMinor),
            Instant.parse(cancellation.createdAt),
            StockOperationId(cancellation.consumptionId.uuid()),
            cancellation.reason,
        ),
        period.toDomain(),
        voidedChargeIds.map { ChargeId(it.uuid()) },
        reversedOffsetIds.map { OffsetId(it.uuid()) },
        Instant.parse(asOf),
    )

/** Преобразует распоряжение и короткую ссылку на передачу */
internal fun DispositionResultDto.toDomain(): DispositionResult {
    val link =
        transfer?.let {
            TransferLink(StockOperationId(it.id.uuid()), PeriodId(it.sourcePeriodId.uuid()), PeriodId(it.targetPeriodId.uuid()))
        }
    return DispositionResult(
        StockMovement.Disposition(
            StockOperationId(disposition.id.uuid()),
            PeriodId(disposition.periodId.uuid()),
            UserId(disposition.authorUserId.uuid()),
            Quantity(disposition.quantity),
            MoneyMinor(disposition.costMinor),
            Instant.parse(disposition.createdAt),
            enumValueOf(disposition.kind),
            disposition.reason,
            link?.targetPeriodId,
        ),
        period.toDomain(),
        link,
        Instant.parse(asOf),
    )
}

/** Разбирает подтвержденное движение из истории */
internal fun StockOperationDto.toDomain(): StockMovement {
    val operationId = StockOperationId(id.uuid())
    val period = PeriodId(periodId.uuid())
    val author = UserId(authorUserId.uuid())
    val quantity = Quantity(quantity)
    val cost = MoneyMinor(costMinor)
    val time = Instant.parse(createdAt)
    val target = targetPeriodId?.uuid()?.let(::PeriodId)
    return when (kind) {
        "CONSUME" -> {
            StockMovement.Consumption(operationId, period, author, quantity, cost, time, cancellationId?.uuid()?.let(::StockOperationId))
        }

        "CANCEL" -> {
            StockMovement.Cancellation(
                operationId,
                period,
                author,
                quantity,
                cost,
                time,
                StockOperationId(requireNotNull(cancelOfId).uuid()),
                requireNotNull(reason),
            )
        }

        "BUYOUT" -> {
            StockMovement.BuyoutTransfer(
                operationId,
                period,
                author,
                quantity,
                cost,
                time,
                requireNotNull(target),
                BuyoutId(requireNotNull(buyoutId).uuid()),
            )
        }

        else -> {
            StockMovement.Disposition(operationId, period, author, quantity, cost, time, DispositionKind.valueOf(kind), reason, target)
        }
    }
}

/** Передает условия создания без изменения сумм и порядка участников */
internal fun NewPurchase.toDto(): PurchaseCreateDto =
    PurchaseCreateDto(
        name,
        unit.name,
        barcode?.value,
        quantity.value,
        totalCost.value,
        purchaseDate.toString(),
        payerUserId.value.toString(),
        split.mode.name,
        split.participants,
    )

/** Различает пропуск и явную очистку barcode при PATCH */
internal fun PurchaseChange.toDto(version: ResourceVersion): JsonObject =
    when (this) {
        is PurchaseChange.Metadata -> {
            buildJsonObject {
                put("changeKind", "METADATA")
                put("expectedVersion", version.value)
                name?.let { put("name", it) }
                purchaseDate?.let { put("purchaseDate", it.toString()) }
                if (barcode is BarcodeChange.Set) {
                    put(
                        "barcode",
                        (barcode as BarcodeChange.Set).value?.value?.let { kotlinx.serialization.json.JsonPrimitive(it) } ?: JsonNull,
                    )
                }
            }
        }

        is PurchaseChange.Financial -> {
            wireJson
                .encodeToJsonElement(
                    PurchaseFinancialChangeDto(
                        "FINANCIAL",
                        version.value,
                        quantity.value,
                        totalCost.value,
                        split.mode.name,
                        split.participants,
                    ),
                ).jsonObject
        }
    }

/** Отправляет количество только при частичном или полном списании в отходы */
internal fun DispositionInput.toDto(): DispositionCreateDto =
    DispositionCreateDto(
        periodId.value.toString(),
        when (action) {
            is DispositionAction.Discard -> "DISCARD"
            is DispositionAction.Take -> "TAKE"
            is DispositionAction.GiveToGroup -> "GIVE_TO_GROUP"
        },
        action.reason,
        (action as? DispositionAction.Discard)?.quantity?.value,
    )

/** Преобразует режим, выбранный пользователем */
internal val SplitSelection.mode: SplitMode
    get() =
        when (this) {
            SplitSelection.Personal -> SplitMode.PERSONAL
            is SplitSelection.Equal -> SplitMode.EQUAL
            SplitSelection.ByConsumption -> SplitMode.BY_CONSUMPTION
        }

/** Передает участников только в режиме EQUAL */
internal val SplitSelection.participants: List<String>?
    get() = (this as? SplitSelection.Equal)?.participantUserIds?.map { it.value.toString() }
