package ru.ngknn.nibby.data.local.mapper

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import ru.ngknn.nibby.data.local.model.BuyoutRecord
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.local.model.ChargeDetailRecord
import ru.ngknn.nibby.data.local.model.DebtOperationRecord
import ru.ngknn.nibby.data.local.model.DebtOperationResultRecord
import ru.ngknn.nibby.data.local.model.DebtPairRecord
import ru.ngknn.nibby.data.local.model.GroupRecord
import ru.ngknn.nibby.data.local.model.HistoryEventRecord
import ru.ngknn.nibby.data.local.model.MembershipRecord
import ru.ngknn.nibby.data.local.model.PurchaseLotRecord
import ru.ngknn.nibby.data.local.model.SnapshotContent
import ru.ngknn.nibby.data.local.model.SnapshotItem
import ru.ngknn.nibby.data.mapper.uuid
import ru.ngknn.nibby.data.remote.dto.DebtDetailsDto
import ru.ngknn.nibby.data.remote.dto.GroupDetailsDto
import ru.ngknn.nibby.data.remote.dto.PageDto

/** Преобразует поля проверенного чтения в версионируемый локальный формат */
internal class SnapshotCodec<D>(
    private val encode: (D) -> SnapshotContent,
    private val decode: (CachedSnapshot) -> D,
    val confirmsGroups: Boolean = false,
) {
    /** Собирает полезную нагрузку для карточки или страницы */
    fun pack(value: D): SnapshotContent = encode(value)

    /** Проверяет версию и восстанавливает входные данные доменного маппера */
    fun unpack(snapshot: CachedSnapshot): D {
        require(snapshot.payloadVersion == 1)
        return decode(snapshot)
    }
}

/** Локальные форматы доступных офлайн проекций */
internal object SnapshotCodecs {
    val groups = page(GroupRecord.serializer(), { it.id }, { it.toRecord() }, GroupRecord::toDto, confirmsGroups = true)
    val members = page(MembershipRecord.serializer(), { it.id }, { it.toRecord() }, MembershipRecord::toDto)
    val lots = page(PurchaseLotRecord.serializer(), { it.id }, { it.toRecord() }, PurchaseLotRecord::toDto)
    val lot = card(PurchaseLotRecord.serializer(), { it.toRecord() }, PurchaseLotRecord::toDto)
    val debtRequests = page(DebtOperationRecord.serializer(), { it.id }, { it.toRecord() }, DebtOperationRecord::toDto)
    val debtRequest = card(DebtOperationResultRecord.serializer(), { it.toRecord() }, DebtOperationResultRecord::toDto)
    val buyouts = page(BuyoutRecord.serializer(), { it.id }, { it.toRecord() }, BuyoutRecord::toDto)
    val buyout = card(BuyoutRecord.serializer(), { it.toRecord() }, BuyoutRecord::toDto)
    val history = page(HistoryEventRecord.serializer(), { it.id }, { it.toRecord() }, HistoryEventRecord::toDto)
    val group =
        card(
            GroupRecord.serializer(),
            { dto: GroupDetailsDto -> GroupRecord(dto.id, dto.name, dto.currencyCode, dto.myRole, dto.createdAt) },
            { GroupDetailsDto(it.id, it.name, it.currencyCode, it.myRole, it.createdAt, invitationCode = null) },
        )
    val debts =
        page(
            DebtPairRecord.serializer(),
            { pair -> listOf(pair.firstUserId.canonicalId(), pair.secondUserId.canonicalId()).sorted().joinToString("/") },
            { it.toRecord() },
            DebtPairRecord::toDto,
        )

    val debtDetails =
        SnapshotCodec<DebtDetailsDto>(
            encode = { dto ->
                SnapshotContent(
                    Json.encodeToString(DebtPairRecord.serializer(), dto.balance.toRecord()),
                    dto.items.map { item ->
                        val record = item.toRecord()
                        SnapshotItem(record.charge.id.canonicalId(), Json.encodeToString(ChargeDetailRecord.serializer(), record))
                    },
                    dto.nextOffset,
                )
            },
            decode = { snapshot ->
                val header = Json.decodeFromString(DebtPairRecord.serializer(), requireNotNull(snapshot.content.header))
                val items =
                    snapshot.content.items.map { item ->
                        val record = Json.decodeFromString(ChargeDetailRecord.serializer(), item.payload)
                        require(record.charge.id.canonicalId() == item.id)
                        record.toDto()
                    }
                DebtDetailsDto(header.toDto(), items, snapshot.content.nextOffset, requireNotNull(snapshot.serverAsOf).toString())
            },
        )

    private fun <D, R> card(
        serializer: KSerializer<R>,
        toRecord: (D) -> R,
        fromRecord: (R) -> D,
    ): SnapshotCodec<D> =
        SnapshotCodec(
            encode = { SnapshotContent(Json.encodeToString(serializer, toRecord(it)), emptyList()) },
            decode = { snapshot ->
                require(snapshot.content.items.isEmpty() && snapshot.content.nextOffset == null)
                fromRecord(Json.decodeFromString(serializer, requireNotNull(snapshot.content.header)))
            },
        )

    private fun <D, R> page(
        serializer: KSerializer<R>,
        id: (R) -> String,
        toRecord: (D) -> R,
        fromRecord: (R) -> D,
        confirmsGroups: Boolean = false,
    ): SnapshotCodec<PageDto<D>> =
        SnapshotCodec(
            encode = { dto ->
                val items =
                    dto.items.map {
                        val record = toRecord(it)
                        SnapshotItem(id(record).itemKey(), Json.encodeToString(serializer, record))
                    }
                SnapshotContent(null, items, dto.nextOffset)
            },
            decode = { snapshot ->
                require(snapshot.content.header == null)
                val items =
                    snapshot.content.items.map { item ->
                        val record = Json.decodeFromString(serializer, item.payload)
                        require(id(record).itemKey() == item.id)
                        fromRecord(record)
                    }
                PageDto(items, snapshot.content.nextOffset, requireNotNull(snapshot.serverAsOf).toString())
            },
            confirmsGroups = confirmsGroups,
        )

    private fun String.itemKey(): String = if ('/' in this) this else canonicalId()

    private fun String.canonicalId(): String = uuid().toString()
}
