package ru.ngknn.nibby.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import ru.ngknn.nibby.data.remote.dto.UserDto
import ru.ngknn.nibby.data.remote.http.wireJson
import java.io.File

/** Проверяет запись, восстановление, повреждение и удаление секрета на Android */
@RunWith(AndroidJUnit4::class)
internal class KeystoreSessionStorageTest {
    /** Проверяет шифрование файла и новый IV при повторной записи */
    @Test
    fun encryptsAndRestoresWithoutExposingSecrets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val storage = KeystoreSessionStorage(context, wireJson)
        val file = File(context.noBackupFilesDir, "nibby-session")
        val user = UserDto("00000000-0000-0000-0000-000000000001", "Sample", "session@example.test")
        val stored = StoredSession("https://example.test/api/v1/", "fake-refresh-secret", user)
        storage.clear()
        try {
            storage.write(stored)
            val first = file.readBytes()
            assertFalse(first.decodeToString().contains(stored.refreshToken))
            assertFalse(first.decodeToString().contains(user.email))
            storage.write(stored)
            val next = file.readBytes()
            assertFalse(first.copyOfRange(1, 13).contentEquals(next.copyOfRange(1, 13)))

            val restarted = KeystoreSessionStorage(context, wireJson)
            val restored = requireNotNull(restarted.read())
            assertEquals(stored.refreshToken, restored.refreshToken)
            assertEquals(user.id, restored.user.id)
            assertEquals(stored.environment, restored.environment)

            next[next.lastIndex] = (next.last().toInt() xor 1).toByte()
            file.writeBytes(next)
            assertThrows(Exception::class.java) { restarted.read() }
        } finally {
            storage.clear()
        }
        assertNull(KeystoreSessionStorage(context, wireJson).read())
    }
}
