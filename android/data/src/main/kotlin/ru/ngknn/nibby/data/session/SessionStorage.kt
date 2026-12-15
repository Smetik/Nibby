package ru.ngknn.nibby.data.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.ngknn.nibby.data.remote.dto.UserDto
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** Данные сессии, которые можно восстановить после перезапуска */
@Serializable
internal class StoredSession(
    val environment: String,
    val refreshToken: String,
    val user: UserDto,
)

/** Хранит сессию атомарно и сообщает об ошибках операций с диском */
internal interface SessionStorage {
    /** Загружает ранее сохраненные секреты */
    fun read(): StoredSession?

    /** Полностью заменяет сохраненную сессию */
    fun write(session: StoredSession)

    /** Удаляет все данные, позволяющие восстановить сессию */
    fun clear()
}

/** Шифрует файл в каталоге без резервного копирования ключом из Android Keystore */
@Singleton
internal class KeystoreSessionStorage
    @Inject
    constructor(
        @ApplicationContext context: Context,
        private val json: Json,
    ) : SessionStorage {
        private val base = File(context.noBackupFilesDir, "nibby-session")
        private val file = AtomicFile(base)

        override fun read(): StoredSession? {
            if (!hasSavedFile()) return null
            val bytes =
                file.openRead().use { input ->
                    val length = input.channel.size()
                    if (length !in MIN_SIZE.toLong()..MAX_SIZE.toLong()) throw IOException("Invalid session file")
                    input.readBytes()
                }
            val buffer = ByteBuffer.wrap(bytes)
            require(buffer.get() == FORMAT_VERSION)
            val iv = ByteArray(IV_BYTES).also { buffer.get(it) }
            val data = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: throw IOException("Missing session key")
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
            return json.decodeFromString(cipher.doFinal(data).decodeToString())
        }

        override fun write(session: StoredSession) {
            val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: generateKey()
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            require(cipher.iv.size == IV_BYTES)
            cipher.updateAAD(byteArrayOf(FORMAT_VERSION))
            val encrypted = cipher.doFinal(json.encodeToString(session).encodeToByteArray())
            val bytes = byteArrayOf(FORMAT_VERSION) + cipher.iv + encrypted
            require(bytes.size in MIN_SIZE..MAX_SIZE)
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                stream.fd.sync()
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
            // AtomicFile сообщает часть ошибок замены только через системный журнал
            if (!file.openRead().use { it.readBytes().contentEquals(bytes) }) throw IOException("Session write failed")
        }

        override fun clear() {
            file.delete()
            val erasedKey =
                runCatching {
                    val store = keyStore()
                    store.deleteEntry(KEY_ALIAS)
                    !store.containsAlias(KEY_ALIAS)
                }.getOrDefault(false)
            if (hasSavedFile() && !erasedKey) throw IOException("Session could not be cleared")
        }

        private fun hasSavedFile(): Boolean = base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()

        private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

        private fun generateKey(): SecretKey {
            val spec =
                KeyGenParameterSpec
                    .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(spec)
                generateKey()
            }
        }

        private companion object {
            const val KEY_ALIAS = "nibby.session.aes"
            const val CIPHER = "AES/GCM/NoPadding"
            const val FORMAT_VERSION: Byte = 1
            const val IV_BYTES = 12
            const val TAG_BITS = 128
            const val MIN_SIZE = 1 + IV_BYTES + TAG_BITS / 8 + 1
            const val MAX_SIZE = 16 * 1024
        }
    }
