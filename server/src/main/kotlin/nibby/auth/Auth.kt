package nibby.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import nibby.core.*
import org.jetbrains.exposed.sql.Table
import org.jetbrains.exposed.sql.selectAll
import kotlinx.serialization.json.JsonObject
import java.time.Instant
import java.util.UUID

private object Users : Table("users") {
    val id = uuid("id")
    val email = varchar("email_normalized", 254)
    val displayName = varchar("display_name", 80)
    val passwordHash = text("password_hash")
}

data class Session(val user: UUID, val id: UUID)

fun Tx.requireSession(session: Session) {
    val active = query("""SELECT 1 FROM auth_sessions WHERE id=? AND user_id=? AND revoked_at IS NULL
        AND refresh_expires_at>now()""", session.id, session.user) { true }.isNotEmpty()
    if (!active) fail(401, "UNAUTHENTICATED", "Войдите в аккаунт.")
}

class Auth(private val store: Store, secret: String, private val mail: ResetMail) {
    private val algorithm = Algorithm.HMAC256(secret.also { require(it.toByteArray().size >= 32) { "JWT_SECRET должен содержать минимум 32 байта" } })
    val verifier = JWT.require(algorithm).withIssuer("nibby").withAudience("nibby-app")
        .withClaimPresence("exp").withClaimPresence("sub").withClaimPresence("sid").build()
    private val dummyHash = Credentials.hash(Credentials.token())

    suspend fun register(email: String, name: String, password: String): Reply {
        val normalized = Credentials.email(email)
        val displayName = name.trim().ifEmpty { invalid("displayName") }
        val hash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Credentials.hash(password) }
        return store.run {
            val userId = query("""INSERT INTO users(email_normalized,display_name,password_hash)
                VALUES (?,?,?) ON CONFLICT(email_normalized) DO NOTHING RETURNING id""", normalized, displayName, hash) {
                it.getObject(1, UUID::class.java)
            }.singleOrNull() ?: fail(409, "EMAIL_EXISTS", "Эта почта уже зарегистрирована.")
            Reply(201, newSession(userId), "/api/v1/me")
        }
    }

    suspend fun login(email: String, password: String): Reply {
        val normalized = Credentials.email(email)
        val record = store.run(true) {
            Users.selectAll().where { Users.email eq normalized }.singleOrNull()?.let { it[Users.id] to it[Users.passwordHash] }
        }
        val matched = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            Credentials.matches(password, record?.second ?: dummyHash)
        }
        if (!matched || record == null) badLogin()
        return store.run {
            val lockedHash = query("SELECT password_hash FROM users WHERE id=? FOR UPDATE", record.first) { it.getString(1) }.single()
            if (lockedHash != record.second) badLogin()
            Reply(200, newSession(record.first))
        }
    }

    private fun badLogin(): Nothing = fail(401, "INVALID_CREDENTIALS", "Неверная почта или пароль.")

    suspend fun refresh(token: String): Reply = store.run {
        val session = query("""SELECT user_id,id FROM auth_sessions WHERE refresh_hash=? AND revoked_at IS NULL
            AND refresh_expires_at>now() FOR UPDATE""", Credentials.digest(token)) {
            Session(it.getObject(1, UUID::class.java), it.getObject(2, UUID::class.java))
        }.singleOrNull() ?: fail(401, "INVALID_REFRESH_TOKEN", "Сессия истекла. Войдите снова.")
        Reply(200, tokens(session, token))
    }

    suspend fun logout(session: Session): Reply = store.run {
        val changed = exec("UPDATE auth_sessions SET revoked_at=now() WHERE id=? AND user_id=? AND revoked_at IS NULL", session.id, session.user)
        if (changed == 0) fail(401, "UNAUTHENTICATED", "Сессия уже завершена.")
        Reply(204)
    }

    suspend fun requestReset(email: String): Reply {
        val normalized = Credentials.email(email)
        val token = Credentials.token()
        val exists = store.run {
            exec("""INSERT INTO password_reset_tokens(user_id,token_hash,expires_at)
                SELECT id,?,now()+interval '30 minutes' FROM users WHERE email_normalized=? FOR UPDATE""",
                Credentials.digest(token), normalized) == 1
        }
        if (exists) mail.enqueue(normalized, token)
        return Reply(202, obj("message" to "Если аккаунт существует, инструкция будет отправлена на почту."))
    }

    suspend fun reset(token: String, newPassword: String): Reply {
        val digest = Credentials.digest(token)
        return store.run {
            val userId = query("""SELECT u.id FROM users u JOIN password_reset_tokens r ON r.user_id=u.id
                WHERE r.token_hash=? AND r.used_at IS NULL AND r.expires_at>now() FOR UPDATE OF u""", digest) {
                it.getObject(1, UUID::class.java)
            }.singleOrNull() ?: invalidReset()
            if (exec("""UPDATE password_reset_tokens SET used_at=now() WHERE token_hash=?
                AND used_at IS NULL AND expires_at>now()""", digest) != 1) invalidReset()
            exec("UPDATE users SET password_hash=? WHERE id=?", Credentials.hash(newPassword), userId)
            exec("UPDATE auth_sessions SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL", userId)
            exec("UPDATE password_reset_tokens SET used_at=now() WHERE user_id=? AND used_at IS NULL", userId)
            Reply(204)
        }
    }

    private fun invalidReset(): Nothing = fail(422, "INVALID_RESET_TOKEN", "Ссылка недействительна или уже использована.")

    private fun Tx.newSession(userId: UUID): JsonObject {
        val token = Credentials.token()
        val sessionId = query("""INSERT INTO auth_sessions(user_id,refresh_hash,refresh_expires_at)
            VALUES (?,?,now()+interval '30 days') RETURNING id""", userId, Credentials.digest(token)) {
            it.getObject(1, UUID::class.java)
        }.single()
        return tokens(Session(userId, sessionId), token)
    }

    private fun Tx.tokens(session: Session, refresh: String): JsonObject {
        val now = Instant.now()
        val jwt = JWT.create().withIssuer("nibby").withAudience("nibby-app").withSubject(session.user.toString())
            .withClaim("sid", session.id.toString()).withIssuedAt(now).withExpiresAt(now.plusSeconds(900))
            .withJWTId(UUID.randomUUID().toString()).sign(algorithm)
        return obj("accessToken" to jwt, "refreshToken" to refresh, "tokenType" to "Bearer", "expiresIn" to 900,
            "user" to profile(session.user))
    }
}

fun Tx.profile(id: UUID): JsonObject {
    val row = Users.selectAll().where { Users.id eq id }.single()
    return obj("id" to id, "displayName" to row[Users.displayName], "email" to row[Users.email])
}
