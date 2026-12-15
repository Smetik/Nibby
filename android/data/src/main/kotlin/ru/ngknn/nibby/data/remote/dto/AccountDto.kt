package ru.ngknn.nibby.data.remote.dto

import kotlinx.serialization.Serializable

/** Поля учетной записи и сессии */
@Serializable
internal class UserDto(
    val id: String,
    val displayName: String,
    val email: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class RegisterRequestDto(
    val email: String,
    val displayName: String,
    val password: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class LoginRequestDto(
    val email: String,
    val password: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class RefreshRequestDto(
    val refreshToken: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class PasswordResetRequestDto(
    val email: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class PasswordResetCompleteDto(
    val token: String,
    val newPassword: String,
)

/** Поля учетной записи и сессии */
@Serializable
internal class TokenPairDto(
    val accessToken: String,
    val refreshToken: String,
    val tokenType: String,
    val expiresIn: Long,
    val user: UserDto,
)

/** Поля учетной записи и сессии */
@Serializable
internal class AcceptedDto(
    val message: String,
)
