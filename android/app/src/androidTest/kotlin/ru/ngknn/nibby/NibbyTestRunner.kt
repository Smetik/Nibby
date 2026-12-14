package ru.ngknn.nibby

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import dagger.hilt.android.testing.HiltTestApplication

/** Настраивает Hilt для тестов */
class NibbyTestRunner : AndroidJUnitRunner() {
    /** Создает тестовое приложение Hilt */
    override fun newApplication(
        cl: ClassLoader,
        className: String,
        context: Context,
    ): Application = super.newApplication(cl, HiltTestApplication::class.java.name, context)
}
