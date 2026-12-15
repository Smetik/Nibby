package ru.ngknn.nibby.data.local.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val KEY = "environmentId = :environment AND accountId = :account AND scopeId = :scope"
private const val FAMILY = "$KEY AND kind = :kind AND queryKey = :query"
private const val SNAPSHOT = "$FAMILY AND `offset` = :offset"
private const val SELECT_SNAPSHOT = """
    SELECT s.*, i.itemId, i.position, i.payload
    FROM cache_snapshots s
    JOIN cache_scopes c ON c.environmentId = s.environmentId AND c.accountId = s.accountId AND c.scopeId = s.scopeId
    LEFT JOIN cache_snapshot_items i ON i.environmentId = s.environmentId AND i.accountId = s.accountId
      AND i.scopeId = s.scopeId AND i.kind = s.kind AND i.queryKey = s.queryKey AND i.`offset` = s.`offset`
    WHERE s.environmentId = :environment AND s.accountId = :account AND s.scopeId = :scope
      AND s.kind = :kind AND s.queryKey = :query AND s.`offset` = :offset AND c.state = 'AVAILABLE'
    ORDER BY i.position
"""

/** Результат атомарного чтения снимка вместе со строкой страницы */
internal data class SnapshotRow(
    @Embedded val snapshot: CacheSnapshotEntity,
    val itemId: String?,
    val position: Int?,
    val payload: String?,
)

/** Корни аккаунтов и состояние доступа к областям */
@Dao
internal interface CacheScopeDao {
    /** Добавляет корень, сохраняя его дочерние снимки */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAccount(entity: CacheAccountEntity)

    /** Добавляет область, сохраняя уже установленную отметку проверки */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addScope(entity: CacheScopeEntity)

    /** Меняет состояние области с сохранением дочерних строк */
    @Upsert
    suspend fun setScope(entity: CacheScopeEntity)

    /** Читает состояние доступа группы */
    @Query("SELECT state FROM cache_scopes WHERE $KEY")
    suspend fun access(
        environment: String,
        account: String,
        scope: String,
    ): String?

    /** Наблюдает доступные группы аккаунта */
    @Query("SELECT scopeId FROM cache_scopes WHERE environmentId = :environment AND accountId = :account AND state = 'AVAILABLE'")
    fun available(
        environment: String,
        account: String,
    ): Flow<List<String>>

    /** Читает группы, скрытые до проверки членства */
    @Query(
        """SELECT scopeId FROM cache_scopes
           WHERE environmentId = :environment AND accountId = :account AND state = 'VERIFY_REQUIRED'""",
    )
    suspend fun awaitingVerification(
        environment: String,
        account: String,
    ): List<String>

    /** Каскадно удаляет область */
    @Query("DELETE FROM cache_scopes WHERE $KEY")
    suspend fun delete(
        environment: String,
        account: String,
        scope: String,
    )

    /** Каскадно удаляет кеш остальных аккаунтов и окружений */
    @Query("DELETE FROM cache_accounts WHERE environmentId != :environment OR accountId != :account")
    suspend fun retain(
        environment: String,
        account: String,
    )

    /** Каскадно удаляет указанный аккаунт */
    @Query("DELETE FROM cache_accounts WHERE environmentId = :environment AND accountId = :account")
    suspend fun deleteAccount(
        environment: String,
        account: String,
    )

    /** Удаляет все закрытые данные при отсутствии сессии */
    @Query("DELETE FROM cache_accounts")
    suspend fun clear()
}

/** Сохраняет и читает карточки и страницы в пределах их полного ключа */
@Dao
internal interface SnapshotDao {
    /** Сохраняет метаданные без каскадной замены родителя */
    @Upsert
    suspend fun upsert(snapshot: CacheSnapshotEntity)

    /** Записывает все строки страницы с проверкой их уникальности */
    @Insert
    suspend fun insertItems(items: List<CacheSnapshotItemEntity>)

    /** Наблюдает атомарный результат одного запроса */
    @Query(SELECT_SNAPSHOT)
    fun observe(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    ): Flow<List<SnapshotRow>>

    /** Удаляет прежние строки при замене снимка */
    @Query("DELETE FROM cache_snapshot_items WHERE $SNAPSHOT")
    suspend fun deleteItems(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    )

    /** Удаляет поврежденный или отсутствующий ресурс и его строки */
    @Query("DELETE FROM cache_snapshots WHERE $SNAPSHOT")
    suspend fun delete(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    )

    /** Отбрасывает хвост после принятия ранее расположенной страницы */
    @Query("DELETE FROM cache_snapshots WHERE $FAMILY AND `offset` > :offset")
    suspend fun deleteTail(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    )

    /** Проверяет, что предшествующая страница выдала именно это смещение */
    @Query(
        """SELECT EXISTS(SELECT 1 FROM cache_snapshots
           WHERE $FAMILY AND `offset` < :offset AND nextOffset = :offset AND invalidatedAt IS NULL)""",
    )
    suspend fun expectsPage(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    ): Boolean

    /** Читает идентификаторы уже сохраненного префикса */
    @Query("SELECT DISTINCT itemId FROM cache_snapshot_items WHERE $FAMILY AND `offset` < :offset")
    suspend fun priorItems(
        environment: String,
        account: String,
        scope: String,
        kind: String,
        query: String,
        offset: Int,
    ): List<String>

    /** Помечает целую проекцию устаревшей с сохранением данных */
    @Query("UPDATE cache_snapshots SET invalidatedAt = :at WHERE $KEY AND kind LIKE :prefix || '%'")
    suspend fun invalidate(
        environment: String,
        account: String,
        scope: String,
        prefix: String,
        at: String,
    )

    /** Удаляет ссылки на потерянную группу из закешированных списков */
    @Query(
        "DELETE FROM cache_snapshot_items WHERE environmentId = :environment AND accountId = :account AND kind = :kind AND itemId = :group",
    )
    suspend fun removeGroupItem(
        environment: String,
        account: String,
        kind: String,
        group: String,
    )
}
