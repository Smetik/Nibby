package ru.ngknn.nibby

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import ru.ngknn.nibby.presentation.NibbyRoot

/** Главная Activity приложения */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Настраивает и запускает интерфейс */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NibbyRoot() }
    }
}
