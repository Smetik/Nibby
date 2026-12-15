package ru.ngknn.nibby.domain

import org.junit.Assert.assertThrows
import org.junit.Test

/** Проверяет, что domain работает без Android */
class DomainClasspathTest {
    /** Проверяет отсутствие Android, библиотек интерфейса, хранения и сети в JVM-пути классов */
    @Test
    fun runsWithoutPlatformAndDataLibraries() {
        val classes =
            listOf(
                "android.os.Build",
                "androidx.compose.runtime.Composer",
                "dagger.hilt.EntryPoint",
                "androidx.room.RoomDatabase",
                "retrofit2.Retrofit",
                "okhttp3.OkHttpClient",
                "io.ktor.client.HttpClient",
            )
        for (className in classes) {
            assertThrows(className, ClassNotFoundException::class.java) {
                Class.forName(className)
            }
        }
    }
}
