package ru.ngknn.nibby.data.local

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.data.local.db.CacheKey
import ru.ngknn.nibby.data.local.db.MIGRATION_1_2
import ru.ngknn.nibby.data.local.db.NibbyCacheDatabase
import ru.ngknn.nibby.data.local.db.RoomSnapshotStore
import ru.ngknn.nibby.data.local.model.ACCOUNT_SCOPE
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.local.model.CachedAccess
import ru.ngknn.nibby.data.local.model.CachedSnapshot
import ru.ngknn.nibby.data.local.model.SnapshotContent
import ru.ngknn.nibby.data.local.model.SnapshotItem
import java.time.Instant
import java.util.UUID

/** Проверяет реальные файлы Room, транзакции и сохранение схемы */
@RunWith(AndroidJUnit4::class)
internal class RoomCacheTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @get:Rule
    val migrations = MigrationTestHelper(instrumentation, NibbyCacheDatabase::class.java)

    @Test
    fun migrationPreservesRowsAndMarksSnapshotsStale() =
        runBlocking {
            val name = "cache-migration-${UUID.randomUUID()}"
            try {
                migrations.createDatabase(name, 1).use { db ->
                    db.execSQL("INSERT INTO cache_accounts VALUES ('env', 'one')")
                    db.execSQL("INSERT INTO cache_scopes VALUES ('env', 'one', 'group', 'AVAILABLE')")
                    db.execSQL(
                        """INSERT INTO cache_snapshots
                           (environmentId,accountId,scopeId,kind,queryKey,`offset`,fetchedAt,serverAsOf,nextOffset,payloadVersion,headerPayload)
                           VALUES ('env','one','group','STOCK/lots','[]',0,'$TIME','$TIME',2,1,'balance')""",
                    )
                    db.execSQL(
                        """INSERT INTO cache_snapshot_items
                           (environmentId,accountId,scopeId,kind,queryKey,`offset`,itemId,position,payload)
                           VALUES ('env','one','group','STOCK/lots','[]',0,'lot-a',0,'5000000000'),
                                  ('env','one','group','STOCK/lots','[]',0,'lot-b',1,'7')""",
                    )
                }
                migrations.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).close()
                open(name).useDatabase { db ->
                    val store = RoomSnapshotStore(db)
                    val key = CacheKey("env", "one", "group", "STOCK/lots", "[]", 0)
                    val restored = requireNotNull(store.observe(key).first())
                    assertEquals(TIME, restored.invalidatedAt)
                    assertEquals(TIME, restored.fetchedAt)
                    assertEquals(TIME, restored.serverAsOf)
                    assertEquals("balance", restored.content.header)
                    assertEquals(2, restored.content.nextOffset)
                    assertEquals(listOf(SnapshotItem("lot-a", "5000000000"), SnapshotItem("lot-b", "7")), restored.content.items)
                    store.removeAccount(CacheAccount("env", "one"))
                    assertNull(store.observe(key).first())
                }
            } finally {
                context.deleteDatabase(name)
            }
        }

    @Test
    fun isolatesAccountsAndGroupsAndTrimsOnlyMatchingTail() =
        runBlocking {
            val name = "cache-reopen-${UUID.randomUUID()}"
            val account = CacheAccount("env", "one")
            val key = CacheKey("env", "one", "group-a", "STOCK/lots", """[2,"filter"]""", 0)
            val otherGroup = key.copy(scopeId = "group-b")
            val otherAccount = key.copy(accountId = "two")
            val otherEnvironment = key.copy(environmentId = "other-env")
            val otherSize = key.copy(queryKey = """[5,"filter"]""")
            val tail = key.copy(offset = 2)
            val groups = key.copy(scopeId = ACCOUNT_SCOPE, kind = "GROUP_LIST/groups", queryKey = "[20]")
            try {
                open(name).useDatabase { db ->
                    val store = RoomSnapshotStore(db)
                    assertNull(store.observe(key).first())
                    assertFalse(store.save(snapshot(tail, listOf("incorrect-tail"))))
                    assertTrue(store.save(snapshot(key, listOf("z", "a"), next = 2)))
                    assertTrue(store.save(snapshot(tail, listOf("b"))))
                    assertTrue(store.save(snapshot(otherGroup, listOf("other-group"))))
                    assertTrue(store.save(snapshot(otherAccount, listOf("other-account"))))
                    assertTrue(store.save(snapshot(otherEnvironment, listOf("other-environment"))))
                    assertTrue(store.save(snapshot(otherSize, listOf("different-limit"))))
                    assertTrue(store.save(snapshot(groups, listOf("group-a", "group-b")), confirmedGroups = listOf("group-a", "group-b")))
                    // Неудачная замена страницы оставляет ее строки целиком
                    val duplicate = runCatching { store.save(snapshot(key, listOf("duplicate", "duplicate"))) }
                    assertTrue(duplicate.isFailure)
                    assertEquals(
                        listOf("z", "a"),
                        store
                            .observe(key)
                            .first()
                            ?.content
                            ?.items
                            ?.map { it.id },
                    )
                    store.invalidate(account, key.scopeId, "STOCK")
                    assertFalse(store.expectsPage(tail))
                }
                open(name).useDatabase { db ->
                    val store = RoomSnapshotStore(db)
                    assertEquals(
                        listOf("z", "a"),
                        store
                            .observe(key)
                            .first()
                            ?.content
                            ?.items
                            ?.map { it.id },
                    )
                    assertNotNull(store.observe(key).first()?.invalidatedAt)
                    assertNotNull(store.observe(otherAccount).first())
                    assertNotNull(store.observe(otherEnvironment).first())
                    assertTrue(store.save(snapshot(key, emptyList())))
                    assertTrue(requireNotNull(store.observe(key).first()).content.items.isEmpty())
                    assertNull(store.observe(tail).first())
                    assertNotNull(store.observe(otherSize).first())
                    store.markAccess(account, key.scopeId, CachedAccess.VERIFY_REQUIRED)
                    assertNull(store.observe(key).first())
                    store.removeGroup(account, key.scopeId)
                    assertNull(store.access(account, key.scopeId))
                    assertEquals(
                        listOf("group-b"),
                        store
                            .observe(groups)
                            .first()
                            ?.content
                            ?.items
                            ?.map { it.id },
                    )
                    assertNotNull(store.observe(groups).first()?.invalidatedAt)
                    assertNotNull(store.observe(otherGroup).first())
                    store.retain(account)
                    assertNull(store.observe(otherAccount).first())
                    assertNull(store.observe(otherEnvironment).first())
                    assertNotNull(store.observe(otherGroup).first())
                }
            } finally {
                context.deleteDatabase(name)
            }
        }

    private fun open(name: String): NibbyCacheDatabase =
        Room.databaseBuilder(context, NibbyCacheDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()

    private fun snapshot(
        key: CacheKey,
        ids: List<String>,
        next: Int? = null,
    ): CachedSnapshot = CachedSnapshot(key, SnapshotContent(null, ids.map { SnapshotItem(it, it) }, next), TIME, TIME)

    private companion object {
        val TIME: Instant = Instant.parse("2026-12-15T12:15:30.123456789Z")
    }
}

/** Закрывает файл Room после каждой части инструментального теста */
internal inline fun <T> NibbyCacheDatabase.useDatabase(block: (NibbyCacheDatabase) -> T): T =
    try {
        block(this)
    } finally {
        close()
    }
