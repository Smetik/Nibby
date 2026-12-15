package ru.ngknn.nibby.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** База подтвержденных снимков Nibby */
@Database(
    entities = [CacheAccountEntity::class, CacheScopeEntity::class, CacheSnapshotEntity::class, CacheSnapshotItemEntity::class],
    version = 2,
    exportSchema = true,
)
internal abstract class NibbyCacheDatabase : RoomDatabase() {
    /** Управляет принадлежностью и доступом к данным */
    abstract fun scopeDao(): CacheScopeDao

    /** Читает и сохраняет снимки */
    abstract fun snapshotDao(): SnapshotDao
}

/** Сохраняет прежние снимки и требует их перепроверить */
internal val MIGRATION_1_2 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE cache_snapshots ADD COLUMN invalidatedAt TEXT")
            db.execSQL("UPDATE cache_snapshots SET invalidatedAt = fetchedAt")
        }
    }
