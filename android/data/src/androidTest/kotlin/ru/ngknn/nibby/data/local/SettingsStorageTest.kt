package ru.ngknn.nibby.data.local

import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.settings.AppearanceSettings
import ru.ngknn.nibby.data.local.settings.FridgeViewPreference
import ru.ngknn.nibby.data.local.settings.NibbySettings
import ru.ngknn.nibby.data.local.settings.StoredActiveGroup
import ru.ngknn.nibby.data.local.settings.ThemePreference
import ru.ngknn.nibby.domain.model.GroupId
import java.io.File
import java.util.UUID

/** Проверяет повторное открытие Preferences DataStore и восстановление после повреждения */
@RunWith(AndroidJUnit4::class)
internal class SettingsStorageTest {
    @Test
    fun preservesAppearanceAndKeepsSelectionAccountScoped() =
        runBlocking {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val file = File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
            val account = CacheAccount("env", "one")
            val id = GroupId(UUID.randomUUID())
            var job = SupervisorJob()
            try {
                val first = open(file, job)
                assertEquals(AppearanceSettings(), NibbySettings(first).appearance.first())
                NibbySettings(first).setTheme(ThemePreference.DARK)
                NibbySettings(first).setFridgeView(FridgeViewPreference.SHELVES)
                StoredActiveGroup(first).select(account, id)
                job.cancelAndJoin()
                job = SupervisorJob()
                val reopened = open(file, job)
                assertEquals(
                    AppearanceSettings(ThemePreference.DARK, FridgeViewPreference.SHELVES),
                    NibbySettings(reopened).appearance.first(),
                )
                val selection = StoredActiveGroup(reopened)
                assertEquals(id, selection.observe(account).first())
                assertNull(selection.observe(account.copy(accountId = "two")).first())
                assertNull(selection.observe(account.copy(environmentId = "other")).first())
                selection.retain(null)
                assertNull(selection.observe(account).first())
                assertEquals(
                    AppearanceSettings(ThemePreference.DARK, FridgeViewPreference.SHELVES),
                    NibbySettings(reopened).appearance.first(),
                )
                job.cancelAndJoin()
                file.writeBytes(byteArrayOf(-1, -1, -1))
                job = SupervisorJob()
                val corrupted = open(file, job)
                assertEquals(AppearanceSettings(), NibbySettings(corrupted).appearance.first())
                assertNull(StoredActiveGroup(corrupted).observe(account).first())
            } finally {
                job.cancelAndJoin()
                file.delete()
            }
            Unit
        }

    private fun open(
        file: File,
        job: Job,
    ) = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = CoroutineScope(job + Dispatchers.IO),
        produceFile = { file },
    )
}
