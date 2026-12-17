package ru.ngknn.nibby.data.repository

import ru.ngknn.nibby.data.local.mapper.SnapshotCodecs
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.mapper.toDto
import ru.ngknn.nibby.data.remote.api.CatalogApi
import ru.ngknn.nibby.data.remote.api.StockApi
import ru.ngknn.nibby.data.remote.dto.CancellationCreateDto
import ru.ngknn.nibby.data.remote.dto.ConsumptionCreateDto
import ru.ngknn.nibby.data.remote.http.ConflictType
import ru.ngknn.nibby.domain.model.Barcode
import ru.ngknn.nibby.domain.model.CommandContext
import ru.ngknn.nibby.domain.model.GroupId
import ru.ngknn.nibby.domain.model.LotId
import ru.ngknn.nibby.domain.model.MoneyMinor
import ru.ngknn.nibby.domain.model.Page
import ru.ngknn.nibby.domain.model.PageRequest
import ru.ngknn.nibby.domain.model.ResourceVersion
import ru.ngknn.nibby.domain.model.stock.CancelConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionInput
import ru.ngknn.nibby.domain.model.stock.ConsumptionQuote
import ru.ngknn.nibby.domain.model.stock.DispositionInput
import ru.ngknn.nibby.domain.model.stock.InventoryFilter
import ru.ngknn.nibby.domain.model.stock.NewPurchase
import ru.ngknn.nibby.domain.model.stock.PurchaseChange
import ru.ngknn.nibby.domain.model.stock.PurchaseLot
import ru.ngknn.nibby.domain.model.stock.StockScope
import ru.ngknn.nibby.domain.repository.ConsumptionPreviewRepository
import ru.ngknn.nibby.domain.repository.ConsumptionRepository
import ru.ngknn.nibby.domain.repository.InventoryRepository
import ru.ngknn.nibby.domain.repository.ProductCatalogRepository
import ru.ngknn.nibby.domain.repository.PurchaseRepository
import javax.inject.Inject

/** Читает подсказку каталога через сервер */
internal class NetworkCatalogRepository
    @Inject
    constructor(
        private val api: CatalogApi,
        private val data: RemoteData,
    ) : ProductCatalogRepository {
        override suspend fun lookup(barcode: Barcode) =
            data.read({ api.product(it, barcode.value) }) { it.toDomain().also { product -> require(product.barcode == barcode) } }
    }

/** Читает партии и передает серверу распоряжения остатком */
internal class NetworkInventoryRepository
    @Inject
    constructor(
        private val api: StockApi,
        private val data: RemoteData,
    ) : InventoryRepository {
        override fun observeAvailableLots(groupId: GroupId) =
            data.observeCompletePage(
                ReadQuery(ReadArea.STOCK, "available-lots", groupId),
                cache = SnapshotCodecs.lots,
                call = { attempt, page ->
                    api.lots(attempt, groupId.wire, page.limit, page.offset, StockScope.AVAILABLE.name, null, null, null, null)
                },
                id = PurchaseLot::id,
                map = { it.toDomain().also { lot -> require(lot.groupId == groupId) } },
            )

        override fun observeLots(
            groupId: GroupId,
            filter: InventoryFilter,
            page: PageRequest,
        ) = data.observePage(
            ReadQuery(
                ReadArea.STOCK,
                "lots",
                groupId,
                listOf(filter.stock.name, filter.search, filter.ownerKind?.name, filter.ownerUserId?.wire, filter.mode?.name),
                page,
            ),
            cache = SnapshotCodecs.lots,
            asOf = Page<PurchaseLot>::asOf,
            call = { attempt, requested ->
                api.lots(
                    attempt,
                    groupId.wire,
                    requested.limit,
                    requested.offset,
                    filter.stock.name,
                    filter.search,
                    filter.ownerKind?.name,
                    filter.ownerUserId?.wire,
                    filter.mode?.name,
                )
            },
        ) { dto, requested -> dto.toDomain(requested) { it.toDomain().also { lot -> require(lot.groupId == groupId) } } }

        override fun observeLot(
            groupId: GroupId,
            lotId: LotId,
        ) = data.observe(
            ReadQuery(ReadArea.STOCK, "lot", groupId, listOf(lotId.value.toString())),
            cache = SnapshotCodecs.lot,
            call = { api.lot(it, groupId.wire, lotId.value.toString()) },
        ) { it.toDomain().also { lot -> require(lot.groupId == groupId && lot.id == lotId) } }

        override suspend fun dispose(
            groupId: GroupId,
            input: DispositionInput,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            setOf(201),
            ConflictType.STOCK,
            call = { api.dispose(it, groupId.wire, input.lotId.value.toString(), context.key, input.toDto()) },
        ) {
            requireNotNull(it).toDomain().also { result ->
                require(result.period.lotId == input.lotId && result.disposition.periodId == input.periodId)
            }
        }
    }

/** Передает условия создания, правки и удаления партии */
internal class NetworkPurchaseRepository
    @Inject
    constructor(
        private val api: StockApi,
        private val data: RemoteData,
    ) : PurchaseRepository {
        override suspend fun add(
            groupId: GroupId,
            input: NewPurchase,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            setOf(201),
            ConflictType.STOCK,
            call = { api.add(it, groupId.wire, context.key, input.toDto()) },
        ) { requireNotNull(it).toDomain().also { lot -> require(lot.groupId == groupId) } }

        override suspend fun update(
            groupId: GroupId,
            lotId: LotId,
            expectedVersion: ResourceVersion,
            change: PurchaseChange,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            conflict = ConflictType.STOCK,
            call = { api.update(it, groupId.wire, lotId.value.toString(), context.key, change.toDto(expectedVersion)) },
        ) { requireNotNull(it).toDomain().also { lot -> require(lot.groupId == groupId && lot.id == lotId) } }

        override suspend fun delete(
            groupId: GroupId,
            lotId: LotId,
            expectedVersion: ResourceVersion,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            setOf(204),
            ConflictType.STOCK,
            call = { api.delete(it, groupId.wire, lotId.value.toString(), context.key, expectedVersion.value) },
            map = {},
        )
    }

/** Передает команды потребления и отмены списания */
internal class NetworkConsumptionRepository
    @Inject
    constructor(
        private val api: StockApi,
        private val data: RemoteData,
    ) : ConsumptionRepository,
        ConsumptionPreviewRepository {
        override suspend fun quote(
            group: GroupId,
            input: ConsumptionInput,
        ) = data.read({
            api.consumptionQuote(it, group.wire, input.lotId.value.toString(), input.periodId.value.toString(), input.quantity.value)
        }) { dto ->
            require(dto.periodId.equals(input.periodId.value.toString(), ignoreCase = true) && dto.quantity == input.quantity.value)
            ConsumptionQuote(MoneyMinor(dto.costMinor), dto.balanceBeforeMinor, dto.balanceAfterMinor)
        }

        override suspend fun record(
            groupId: GroupId,
            input: ConsumptionInput,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            setOf(201),
            ConflictType.STOCK,
            call = {
                api.consume(
                    it,
                    groupId.wire,
                    input.lotId.value.toString(),
                    context.key,
                    ConsumptionCreateDto(
                        input.periodId.value.toString(),
                        input.quantity.value,
                        input.quote?.cost?.value,
                        input.quote?.balanceAfter,
                    ),
                )
            },
        ) {
            requireNotNull(it).toDomain().also { result ->
                require(
                    result.period.lotId == input.lotId && result.period.id == input.periodId &&
                        result.consumption.authorUserId == context.accountId,
                )
            }
        }

        override suspend fun cancel(
            groupId: GroupId,
            input: CancelConsumptionInput,
            context: CommandContext,
        ) = data.command(
            context,
            groupId,
            stockChanges,
            setOf(200, 201),
            ConflictType.STOCK,
            call = { api.cancel(it, groupId.wire, input.consumptionId.value.toString(), context.key, CancellationCreateDto(input.reason)) },
        ) {
            requireNotNull(it).toDomain().also { result ->
                require(result.cancellation.consumptionId == input.consumptionId && result.cancellation.authorUserId == context.accountId)
            }
        }
    }

private val stockChanges = setOf(ReadArea.STOCK, ReadArea.GROUP, ReadArea.BUYOUT, ReadArea.LEDGER, ReadArea.HISTORY)
