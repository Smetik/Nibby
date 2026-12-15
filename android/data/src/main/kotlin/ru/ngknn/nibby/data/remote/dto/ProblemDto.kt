package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Структура диагностических данных API */
@Serializable
internal class ProblemDto(
    val code: String,
    val traceId: String,
    val fields: List<FieldErrorDto>? = null,
    val current: ConflictStateDto? = null,
)

/** Структура диагностических данных API */
@Serializable
internal class FieldErrorDto(
    val field: String,
    val reason: String,
)

/** Структура диагностических данных API */
@Serializable
internal class ConflictStateDto(
    val resourceId: String,
    val state: String? = null,
    val currentQuantity: Long? = null,
    val currentVersion: Long? = null,
    val currentDebtMinor: Long? = null,
)
