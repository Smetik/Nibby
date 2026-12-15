package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Страница ответа с серверным смещением и временем снимка */
@Serializable
internal class PageDto<T>(
    val items: List<T>,
    val nextOffset: Int?,
    val asOf: String,
)
