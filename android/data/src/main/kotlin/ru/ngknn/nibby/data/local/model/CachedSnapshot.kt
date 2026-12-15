package ru.ngknn.nibby.data.local.model

import ru.ngknn.nibby.data.local.db.CacheKey
import java.time.Instant

/** Область данных одного аккаунта в настроенном окружении */
internal data class CacheAccount(
    val environmentId: String,
    val accountId: String,
)

/** Подтверждение доступа к группе */
internal enum class CachedAccess { AVAILABLE, VERIFY_REQUIRED }

/** Сериализованное содержимое и порядок строк одного чтения */
internal data class SnapshotContent(
    val header: String?,
    val items: List<SnapshotItem>,
    val nextOffset: Int? = null,
)

/** Строка локальной страницы с устойчивым идентификатором */
internal data class SnapshotItem(
    val id: String,
    val payload: String,
)

/** Сохраненное чтение с серверными метаданными и отметкой инвалидации */
internal data class CachedSnapshot(
    val key: CacheKey,
    val content: SnapshotContent,
    val fetchedAt: Instant,
    val serverAsOf: Instant?,
    val invalidatedAt: Instant? = null,
    val payloadVersion: Int = 1,
)

internal const val ACCOUNT_SCOPE = "@account"
internal const val GROUPS_KIND = "GROUP_LIST/groups"
