package ru.ngknn.nibby.data.session

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import ru.ngknn.nibby.data.di.RefreshTransport
import ru.ngknn.nibby.data.local.LocalSessionData
import ru.ngknn.nibby.data.local.model.CacheAccount
import ru.ngknn.nibby.data.mapper.toDomain
import ru.ngknn.nibby.data.remote.api.AuthApi
import ru.ngknn.nibby.data.remote.dto.RefreshRequestDto
import ru.ngknn.nibby.data.remote.dto.TokenPairDto
import ru.ngknn.nibby.data.remote.http.HttpExecutor
import ru.ngknn.nibby.data.remote.http.NetworkStatus
import ru.ngknn.nibby.data.remote.http.RequestAttempt
import ru.ngknn.nibby.data.remote.http.RequestRejected
import ru.ngknn.nibby.domain.model.DomainError
import ru.ngknn.nibby.domain.model.Outcome
import ru.ngknn.nibby.domain.model.UserId
import ru.ngknn.nibby.domain.model.auth.SessionState
import ru.ngknn.nibby.domain.model.auth.SessionVerification
import ru.ngknn.nibby.domain.model.auth.SignOutReason
import ru.ngknn.nibby.domain.model.auth.User
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Срок действия и значение access-токена в памяти */
internal class AccessToken(
    val value: String,
    private val receivedAt: Long,
    private val expiresIn: Long,
) {
    /** Начинает обновление до истечения токена */
    fun isUsable(): Boolean = expiresIn - TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - receivedAt) > minOf(30, expiresIn / 2)
}

/** Область запросов одного входа в аккаунт */
internal class SessionLease(
    val accountId: UserId,
    val lifetime: CompletableJob,
    var saved: StoredSession,
    var token: AccessToken?,
)

/** Захваченные данные для отзыва уже закрытой локальной сессии */
internal class ClosedSession(
    val stored: StoredSession?,
    val token: AccessToken?,
)

/** Проверенная пара токенов и ее профиль */
internal class SessionTokens(
    val stored: StoredSession,
    val access: AccessToken,
    val user: User,
)

/** Сериализует изменения сессии и объединяет конкурентные обновления токена */
@Singleton
internal class SessionCoordinator
    @Inject
    constructor(
        private val storage: SessionStorage,
        @param:RefreshTransport private val auth: AuthApi,
        private val http: HttpExecutor,
        val baseUrl: HttpUrl,
        private val local: LocalSessionData,
        private val network: NetworkStatus,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val lock = Mutex()
        private val current = MutableStateFlow<SessionLease?>(null)
        private val state = MutableStateFlow<SessionState>(SessionState.Restoring)

        @Volatile
        private var signOutReason = SignOutReason.NO_SESSION
        private var authTicket = 0L
        private var refresh: Deferred<Outcome<AccessToken>>? = null
        private var cooldown: Cooldown? = null

        /** Граница, за которой результаты старых запросов теряют доступ */
        val leases = current.asStateFlow()

        /** Восстановление, вход и завершение сессии */
        val states = state.asStateFlow()

        private val initial = scope.async { restore() }

        init {
            scope.launch { initial.await()?.let { access(it) } }
        }

        /** Дожидается чтения локального секрета */
        suspend fun ready() {
            initial.await()
        }

        /** Резервирует попытку входа, чтобы поздний ответ не отменил выход или новый вход */
        suspend fun beginLogin(): Long {
            ready()
            return lock.withLock { ++authTicket }
        }

        /** Сохраняет refresh и публикует сессию только после записи */
        suspend fun install(
            ticket: Long,
            tokens: SessionTokens,
        ): Outcome<User> =
            withContext(Dispatchers.IO) {
                lock.withLock {
                    if (ticket != authTicket) return@withLock Outcome.Failure(DomainError.AccountChanged)
                    if (!write(tokens.stored)) return@withLock Outcome.Indeterminate(DomainError.LocalStorage)
                    withContext(NonCancellable) {
                        signOutReason = SignOutReason.NO_SESSION
                        val previous = current.value
                        current.value = null
                        previous?.lifetime?.cancel()
                        stopRefresh()
                        val lease = SessionLease(tokens.user.id, Job(), tokens.stored, tokens.access)
                        prepareCache(cacheAccount(lease))
                        current.value = lease
                        state.value = SessionState.SignedIn(tokens.user, SessionVerification.Verified)
                        Outcome.Success(tokens.user)
                    }
                }
            }

        /** Закрывает текущую сессию до попытки ее серверного отзыва */
        suspend fun close(): Outcome<ClosedSession> =
            withContext(NonCancellable + Dispatchers.IO) {
                ready()
                lock.withLock {
                    val previous = current.value
                    val cleared = signOut(SignOutReason.LOGGED_OUT)
                    if (cleared) {
                        Outcome.Success(ClosedSession(previous?.saved, previous?.token))
                    } else {
                        Outcome.Failure(DomainError.LocalStorage)
                    }
                }
            }

        /** Получает токен, используя одно обновление для всех запросов той же сессии */
        suspend fun access(
            lease: SessionLease,
            rejected: AccessToken? = null,
        ): Outcome<AccessToken> {
            val pending =
                lock.withLock {
                    if (current.value !== lease) return Outcome.Failure(inactive(lease))
                    lease.token?.takeIf { it !== rejected && it.isUsable() }?.let { return Outcome.Success(it) }
                    if (lease.token === rejected) lease.token = null
                    cooldown
                        ?.takeIf { it.isActive() && (it.error != DomainError.Offline || !network.isConnected()) }
                        ?.let { return Outcome.Failure(it.error) }
                    refresh ?: scope.async(start = CoroutineStart.LAZY) { renew(lease, lease.saved) }.also {
                        refresh = it
                        it.start()
                    }
                }
            return try {
                pending.await()
            } catch (error: CancellationException) {
                if (current.value === lease) throw error
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                Outcome.Failure(inactive(lease))
            }
        }

        /** Помечает окончательно отклоненный access-токен для следующего вызова */
        suspend fun reject(
            lease: SessionLease,
            token: AccessToken,
        ) {
            lock.withLock {
                if (current.value === lease && lease.token === token) lease.token = null
            }
        }

        /** Закрывает сессию, если сервер отклонил проверку профиля этого входа */
        suspend fun expire(lease: SessionLease) {
            lock.withLock {
                if (current.value === lease) signOut(SignOutReason.SESSION_EXPIRED)
            }
        }

        /** Проверяет актуальность сессии прямо перед добавлением Bearer */
        fun bearer(
            lease: SessionLease,
            token: AccessToken,
        ): String {
            if (current.value !== lease) throw RequestRejected(inactive(lease))
            return token.value
        }

        /** Возвращает причину закрытия доступа */
        fun inactive(lease: SessionLease? = null): DomainError =
            if (lease != null && current.value != null && current.value !== lease) {
                DomainError.AccountChanged
            } else if (signOutReason == SignOutReason.SESSION_EXPIRED) {
                DomainError.SessionExpired()
            } else {
                DomainError.SessionRequired()
            }

        /** Проверяет профиль и параметры пары при входе и refresh */
        fun tokens(dto: TokenPairDto): SessionTokens {
            require(dto.expiresIn > 0 && dto.tokenType == "Bearer")
            require(validSecret(dto.accessToken) && validSecret(dto.refreshToken))
            return SessionTokens(
                StoredSession(baseUrl.toString(), dto.refreshToken, dto.user),
                AccessToken(dto.accessToken, System.nanoTime(), dto.expiresIn),
                dto.user.toDomain(),
            )
        }

        /** Обновляет захваченную пару без открытия локальной сессии */
        suspend fun refreshStored(saved: StoredSession): Outcome<SessionTokens> =
            http.execute(
                RequestAttempt(),
                mutation = false,
                statuses = setOf(200),
                call = { auth.refresh(it, RefreshRequestDto(saved.refreshToken)) },
                map = {
                    val pair = tokens(requireNotNull(it))
                    require(pair.user.id == saved.user.toDomain().id)
                    pair
                },
            )

        /** Возвращает владельца кеша для захваченной сессии */
        fun cacheAccount(lease: SessionLease): CacheAccount = CacheAccount(baseUrl.toString(), lease.accountId.value.toString())

        private suspend fun restore(): SessionLease? {
            val saved =
                try {
                    storage.read()?.also {
                        require(it.environment == baseUrl.toString() && validSecret(it.refreshToken))
                        it.user.toDomain()
                    }
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    signOut(SignOutReason.SESSION_EXPIRED)
                    return null
                }
            if (saved == null) {
                prepareCache(null)
                state.value = SessionState.SignedOut(SignOutReason.NO_SESSION)
                return null
            }
            return SessionLease(saved.user.toDomain().id, Job(), saved, null).also {
                prepareCache(cacheAccount(it))
                current.value = it
            }
        }

        private suspend fun renew(
            lease: SessionLease,
            saved: StoredSession,
        ): Outcome<AccessToken> {
            val result = refreshStored(saved)
            return lock.withLock {
                if (current.value !== lease) return@withLock Outcome.Failure(inactive(lease))
                refresh = null
                when (result) {
                    is Outcome.Success -> {
                        val tokens = result.value
                        val updated = saved.refreshToken != tokens.stored.refreshToken || saved.user.toDomain() != tokens.user
                        if (updated && !write(tokens.stored)) {
                            temporary(lease, DomainError.LocalStorage)
                        } else {
                            lease.saved = tokens.stored
                            lease.token = tokens.access
                            cooldown = null
                            state.value = SessionState.SignedIn(tokens.user, SessionVerification.Verified)
                            Outcome.Success(tokens.access)
                        }
                    }

                    is Outcome.Failure -> {
                        if (result.error is DomainError.SessionExpired && result.error.remote?.code == "INVALID_REFRESH_TOKEN") {
                            val cleared = signOut(SignOutReason.SESSION_EXPIRED)
                            if (cleared) result else Outcome.Failure(DomainError.LocalStorage)
                        } else {
                            temporary(lease, result.error)
                        }
                    }

                    is Outcome.Indeterminate -> {
                        temporary(lease, result.cause)
                    }
                }
            }
        }

        private fun temporary(
            lease: SessionLease,
            error: DomainError,
        ): Outcome.Failure {
            val seconds = (error as? DomainError.RateLimited)?.retryAfterSeconds ?: 3
            cooldown = Cooldown(error, seconds, System.nanoTime())
            state.value = SessionState.SignedIn(lease.saved.user.toDomain(), SessionVerification.Cached(error))
            return Outcome.Failure(error)
        }

        private suspend fun signOut(reason: SignOutReason): Boolean {
            ++authTicket
            signOutReason = reason
            val previous = current.value
            current.value = null
            previous?.lifetime?.cancel()
            stopRefresh()
            val secretsCleared = runCatching { storage.clear() }.isSuccess
            val cacheCleared = prepareCache(null)
            state.value = SessionState.SignedOut(reason)
            return secretsCleared && cacheCleared
        }

        private suspend fun prepareCache(account: CacheAccount?): Boolean =
            try {
                local.activate(account)
                true
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                false
            }

        private fun stopRefresh() {
            refresh?.cancel()
            refresh = null
            cooldown = null
        }

        private fun write(saved: StoredSession): Boolean = runCatching { storage.write(saved) }.isSuccess

        private fun validSecret(value: String): Boolean = value.isNotEmpty() && value.all { it in '!'..'~' }

        private class Cooldown(
            val error: DomainError,
            val seconds: Long,
            val since: Long,
        ) {
            fun isActive(): Boolean = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - since) < seconds
        }
    }
