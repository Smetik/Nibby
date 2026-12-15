package ru.ngknn.nibby.data.local.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

/** Корень всех снимков аккаунта в конкретном API-окружении */
@Entity(tableName = "cache_accounts", primaryKeys = ["environmentId", "accountId"])
internal data class CacheAccountEntity(
    val environmentId: String,
    val accountId: String,
)

/** Подтвержденная область чтения или область, ожидающая проверки членства */
@Entity(
    tableName = "cache_scopes",
    primaryKeys = ["environmentId", "accountId", "scopeId"],
    foreignKeys = [
        ForeignKey(
            entity = CacheAccountEntity::class,
            parentColumns = ["environmentId", "accountId"],
            childColumns = ["environmentId", "accountId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class CacheScopeEntity(
    val environmentId: String,
    val accountId: String,
    val scopeId: String,
    val state: String,
)

/** Полный ключ страницы или карточки */
internal data class CacheKey(
    val environmentId: String,
    val accountId: String,
    val scopeId: String,
    val kind: String,
    val queryKey: String,
    val offset: Int,
)

/** Метаданные чтения и данные карточки либо общий заголовок страницы */
@Entity(
    tableName = "cache_snapshots",
    primaryKeys = ["environmentId", "accountId", "scopeId", "kind", "queryKey", "offset"],
    foreignKeys = [
        ForeignKey(
            entity = CacheScopeEntity::class,
            parentColumns = ["environmentId", "accountId", "scopeId"],
            childColumns = ["environmentId", "accountId", "scopeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
internal data class CacheSnapshotEntity(
    @Embedded val key: CacheKey,
    val fetchedAt: String,
    val serverAsOf: String?,
    val nextOffset: Int?,
    val payloadVersion: Int,
    val headerPayload: String?,
    val invalidatedAt: String?,
)

/** Строка страницы в исходном порядке сервера */
@Entity(
    tableName = "cache_snapshot_items",
    primaryKeys = ["environmentId", "accountId", "scopeId", "kind", "queryKey", "offset", "itemId"],
    foreignKeys = [
        ForeignKey(
            entity = CacheSnapshotEntity::class,
            parentColumns = ["environmentId", "accountId", "scopeId", "kind", "queryKey", "offset"],
            childColumns = ["environmentId", "accountId", "scopeId", "kind", "queryKey", "offset"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["environmentId", "accountId", "scopeId", "kind", "queryKey", "offset", "position"], unique = true),
        Index(value = ["environmentId", "accountId", "kind", "itemId"]),
    ],
)
internal data class CacheSnapshotItemEntity(
    @Embedded val key: CacheKey,
    val itemId: String,
    val position: Int,
    val payload: String,
)
