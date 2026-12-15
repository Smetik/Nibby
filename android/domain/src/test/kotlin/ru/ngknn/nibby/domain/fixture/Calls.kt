package ru.ngknn.nibby.domain.fixture

/** Журнал вызовов тестового источника данных */
internal class Calls {
    private val entries = mutableListOf<Call>()
    val all: List<Call> get() = entries.toList()

    /** Сохраняет имя метода и аргументы для проверки вызова */
    fun record(
        method: String,
        vararg arguments: Any?,
    ) {
        entries += Call(method, arguments.toList())
    }
}

/** Один вызов с исходными аргументами */
internal data class Call(
    val method: String,
    val arguments: List<Any?>,
)

internal fun call(
    method: String,
    vararg arguments: Any?,
): Call = Call(method, arguments.toList())
