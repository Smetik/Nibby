package ru.ngknn.nibby.data.local.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.domain.model.GroupId
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Режим темы приложения */
enum class ThemePreference { SYSTEM, LIGHT, DARK }

/** Представление холодильника по умолчанию */
enum class FridgeViewPreference { LIST, SHELVES }

/** Настройки внешнего вида этой установки */
data class AppearanceSettings(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val fridgeView: FridgeViewPreference = FridgeViewPreference.LIST,
)

/** Выбор группы с привязкой к аккаунту и окружению */
internal interface ActiveGroupPreferences {
    /** Наблюдает выбор только для указанного аккаунта */
    fun observe(account: CacheAccount): Flow<GroupId?>

    /** Сохраняет подтвержденный выбор группы */
    suspend fun select(
        account: CacheAccount,
        groupId: GroupId,
    )

    /** Сбрасывает выбор, если он относится к указанной группе */
    suspend fun clearGroup(
        account: CacheAccount,
        groupId: GroupId,
    )

    /** Оставляет выбор только для действующего аккаунта */
    suspend fun retain(account: CacheAccount?)
}

/** Хранит предпочтения установки и выбор группы в Preferences DataStore */
@Singleton
class NibbySettings
    @Inject
    internal constructor(
        private val store: DataStore<Preferences>,
    ) {
        /** Наблюдает тему и представление холодильника */
        val appearance: Flow<AppearanceSettings> =
            store
                .safePreferences()
                .map { values ->
                    AppearanceSettings(
                        ThemePreference.entries.firstOrNull { it.name == values[THEME] } ?: ThemePreference.SYSTEM,
                        FridgeViewPreference.entries.firstOrNull { it.name == values[FRIDGE] } ?: FridgeViewPreference.LIST,
                    )
                }.distinctUntilChanged()

        /** Сохраняет выбранный режим темы */
        suspend fun setTheme(theme: ThemePreference) {
            store.edit { it[THEME] = theme.name }
        }

        /** Сохраняет выбранное представление холодильника */
        suspend fun setFridgeView(view: FridgeViewPreference) {
            store.edit { it[FRIDGE] = view.name }
        }

        private companion object {
            val THEME = stringPreferencesKey("theme")
            val FRIDGE = stringPreferencesKey("fridge_view")
        }
    }

/** Хранит привязку активной группы в том же файле настроек */
@Singleton
internal class StoredActiveGroup
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) : ActiveGroupPreferences {
        override fun observe(account: CacheAccount): Flow<GroupId?> =
            store.safePreferences().map { it.selection(account) }.distinctUntilChanged()

        override suspend fun select(
            account: CacheAccount,
            groupId: GroupId,
        ) {
            store.edit {
                it[ENVIRONMENT] = account.environmentId
                it[ACCOUNT] = account.accountId
                it[GROUP] = groupId.value.toString()
            }
        }

        override suspend fun clearGroup(
            account: CacheAccount,
            groupId: GroupId,
        ) {
            store.edit { if (it.selection(account) == groupId) it.clearSelection() }
        }

        override suspend fun retain(account: CacheAccount?) {
            store.edit { if (account == null || it.selection(account) == null) it.clearSelection() }
        }

        private fun Preferences.selection(account: CacheAccount): GroupId? {
            if (this[ENVIRONMENT] != account.environmentId || this[ACCOUNT] != account.accountId) return null
            val raw = this[GROUP] ?: return null
            return runCatching { UUID.fromString(raw) }.getOrNull()?.takeIf { it.toString() == raw }?.let(::GroupId)
        }

        private fun androidx.datastore.preferences.core.MutablePreferences.clearSelection() {
            remove(ENVIRONMENT)
            remove(ACCOUNT)
            remove(GROUP)
        }

        private companion object {
            val ENVIRONMENT = stringPreferencesKey("active_environment")
            val ACCOUNT = stringPreferencesKey("active_account")
            val GROUP = stringPreferencesKey("active_group")
        }
    }

private fun DataStore<Preferences>.safePreferences(): Flow<Preferences> =
    data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }
