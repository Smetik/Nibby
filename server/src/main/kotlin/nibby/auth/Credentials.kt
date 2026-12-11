package nibby.auth

import nibby.core.invalid
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

object Credentials {
    private val random = SecureRandom()
    private val encoder = Base64.getEncoder().withoutPadding()
    private val emailPattern = Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")

    fun email(raw: String): String = raw.trim().lowercase(Locale.ROOT).also {
        if (it.length !in 3..254 || !it.matches(emailPattern)) invalid("email")
    }

    fun token(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes(32))

    fun digest(token: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(token.toByteArray())

    private fun bytes(size: Int) = ByteArray(size).also(random::nextBytes)

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val parameters = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13).withSalt(salt)
            .withMemoryAsKB(19456).withIterations(2).withParallelism(1).build()
        val input = password.toByteArray(Charsets.UTF_8)
        return try {
            ByteArray(32).also { hash -> Argon2BytesGenerator().apply { init(parameters) }.generateBytes(input, hash) }
        } finally { input.fill(0) }
    }

    fun hash(password: String): String {
        val salt = bytes(16)
        return listOf("", "argon2id", "v=19", "m=19456,t=2,p=1", encoder.encodeToString(salt),
            encoder.encodeToString(derive(password, salt))).joinToString("$")
    }

    fun matches(password: String, stored: String): Boolean {
        val fields = stored.split('$')
        if (fields.size != 6 || fields.take(4) != listOf("", "argon2id", "v=19", "m=19456,t=2,p=1")) return false
        return try {
            val salt = Base64.getDecoder().decode(fields[4])
            MessageDigest.isEqual(derive(password, salt), Base64.getDecoder().decode(fields[5]))
        } catch (_: IllegalArgumentException) { false }
    }
}
