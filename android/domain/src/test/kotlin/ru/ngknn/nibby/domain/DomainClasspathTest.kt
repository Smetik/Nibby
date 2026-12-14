package ru.ngknn.nibby.domain

import org.junit.Assert.assertThrows
import org.junit.Test

/** Проверяет, что domain работает без Android */
class DomainClasspathTest {
    /** Проверяет, что класс `android.os.Build` недоступен */
    @Test
    fun runsWithoutAndroidRuntime() {
        assertThrows(ClassNotFoundException::class.java) {
            Class.forName("android.os.Build")
        }
    }
}
