package nibby.core

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.transactions.transaction
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID


class Store(url: String, user: String, password: String) : AutoCloseable {
    private val pool = HikariDataSource(HikariConfig().apply {
        jdbcUrl = url
        username = user
        this.password = password
        maximumPoolSize = 10
    })
    private val db = Database.connect(pool)

    init {
        try {
            pool.connection.use { connection ->
                val bypass = connection.createStatement().use { stmt ->
                    stmt.executeQuery("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user").use {
                        it.next(); it.getBoolean(1)
                    }
                }
                require(!bypass) { "Для Nibby нужна роль PostgreSQL без SUPERUSER и BYPASSRLS." }
            }
        } catch (e: Exception) {
            pool.close()
            throw e
        }
    }


    suspend fun <T> run(readOnly: Boolean = false, block: Tx.() -> T): T = withContext(Dispatchers.IO) {
        val isolation = if (readOnly) Connection.TRANSACTION_REPEATABLE_READ else Connection.TRANSACTION_READ_COMMITTED
        transaction(isolation, readOnly, db) {
            maxAttempts = 1
            Tx(connection.connection as Connection).block()
        }
    }

    override fun close() = pool.close()
}


    internal fun migrateDatabase(
        url: String,
        user: String,
        password: String
    ) {
        Flyway.configure()
            .dataSource(url, user, password)
            .load()
            .migrate()
    }

data class Member(val id: UUID, val userId: UUID, val role: String)


class Tx(private val connection: Connection) {
    private fun statement(sql: String, args: Array<out Any?>): PreparedStatement =
        connection.prepareStatement(sql).apply {
            args.forEachIndexed { index, value ->
                when (value) {
                    is Instant -> setTimestamp(index + 1, Timestamp.from(value))
                    is JsonObject -> setObject(index + 1, value.toString(), java.sql.Types.OTHER)
                    else -> setObject(index + 1, value)
                }
            }
        }


    fun <T> query(sql: String, vararg args: Any?, map: (ResultSet) -> T): List<T> =
        statement(sql, args).use { stmt -> stmt.executeQuery().use { rows -> buildList { while (rows.next()) add(map(rows)) } } }


    fun exec(sql: String, vararg args: Any?): Int = statement(sql, args).use { it.executeUpdate() }


    fun scope(group: UUID) {
        query("SELECT set_config('nibby.group_id', ?, true)", group.toString()) { }
    }


    fun nextSequence(group: UUID): Long = query(
        "UPDATE households SET next_sequence=next_sequence+1 WHERE id=? RETURNING next_sequence-1", group
    ) { it.getLong(1) }.single()


    fun event(group: UUID, actor: UUID, kind: String, resourceType: String, resource: UUID, details: JsonObject,
              quantity: Long? = null, amountMinor: Long? = null, beforeVersion: Long? = null,
              afterVersion: Long? = null, relatedIds: List<UUID> = emptyList(), reason: String? = null,
              id: UUID = UUID.randomUUID(), commandResult: JsonObject? = null): UUID {
        val snapshot = obj("details" to details, "quantity" to quantity, "amountMinor" to amountMinor,
            "beforeVersion" to beforeVersion, "afterVersion" to afterVersion, "relatedIds" to relatedIds, "reason" to reason)
        val payload = if (commandResult == null) snapshot else JsonObject(snapshot + ("commandResult" to commandResult))
        exec("""INSERT INTO history_events(id,group_id,actor_membership_id,kind,sequence,resource_type,resource_id,payload)
            VALUES (?,?,?,?,?,?,?,?::jsonb)""", id, group, actor, kind, nextSequence(group), resourceType, resource, payload.toString())
        return id
    }


    fun member(group: UUID, user: UUID, lock: Boolean): Member {
        if (lock) query("SELECT id FROM households WHERE id=? FOR UPDATE", group) { }.singleOrNull() ?: notFound()
        return query("SELECT id,role FROM memberships WHERE group_id=? AND user_id=? AND state='ACTIVE'", group, user) {
            Member(it.getObject(1, UUID::class.java), user, it.getString(2))
        }.singleOrNull()?.also { scope(group) } ?: notFound()
    }
}
