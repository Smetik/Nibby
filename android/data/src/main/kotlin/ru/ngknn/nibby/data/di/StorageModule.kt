package ru.ngknn.nibby.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import ru.ngknn.nibby.data.local.db.MIGRATION_1_2
import ru.ngknn.nibby.data.local.db.NibbyCacheDatabase
import ru.ngknn.nibby.data.local.db.RoomSnapshotStore
import ru.ngknn.nibby.data.local.db.SnapshotStore
import ru.ngknn.nibby.data.local.settings.ActiveGroupPreferences
import ru.ngknn.nibby.data.local.settings.StoredActiveGroup
import javax.inject.Singleton

/** Подключает локальные данные к графу приложения */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class StorageModule {
    /** Источник подтвержденных снимков */
    @Binds @Singleton
    abstract fun snapshotStore(implementation: RoomSnapshotStore): SnapshotStore

    /** Хранилище выбора группы */
    @Binds
    abstract fun activeGroup(implementation: StoredActiveGroup): ActiveGroupPreferences

    companion object {
        /** Открывает базу с явным маршрутом миграции */
        @Provides @Singleton
        fun database(
            @ApplicationContext context: Context,
        ): NibbyCacheDatabase =
            Room
                .databaseBuilder(context, NibbyCacheDatabase::class.java, "nibby-cache.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** Открывает один файл настроек на приложение */
        @Provides @Singleton
        fun preferences(
            @ApplicationContext context: Context,
        ): DataStore<Preferences> =
            PreferenceDataStoreFactory.create(
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
                produceFile = { context.preferencesDataStoreFile("nibby-settings") },
            )
    }
}
