package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.AcceptedDto
import ru.ngknn.nibby.data.remote.dto.LoginRequestDto
import ru.ngknn.nibby.data.remote.dto.PasswordResetCompleteDto
import ru.ngknn.nibby.data.remote.dto.PasswordResetRequestDto
import ru.ngknn.nibby.data.remote.dto.RefreshRequestDto
import ru.ngknn.nibby.data.remote.dto.RegisterRequestDto
import ru.ngknn.nibby.data.remote.dto.TokenPairDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface AuthApi {
    /** POST auth/register */
    @POST("auth/register")
    suspend fun register(
        @Tag attempt: RequestAttempt,
        @Body body: RegisterRequestDto,
    ): Response<TokenPairDto>

    /** POST auth/login */
    @POST("auth/login")
    suspend fun login(
        @Tag attempt: RequestAttempt,
        @Body body: LoginRequestDto,
    ): Response<TokenPairDto>

    /** POST auth/refresh */
    @POST("auth/refresh")
    suspend fun refresh(
        @Tag attempt: RequestAttempt,
        @Body body: RefreshRequestDto,
    ): Response<TokenPairDto>

    /** POST auth/password-reset-requests */
    @POST("auth/password-reset-requests")
    suspend fun requestPasswordReset(
        @Tag attempt: RequestAttempt,
        @Body body: PasswordResetRequestDto,
    ): Response<AcceptedDto>

    /** POST auth/password-resets */
    @POST("auth/password-resets")
    suspend fun resetPassword(
        @Tag attempt: RequestAttempt,
        @Body body: PasswordResetCompleteDto,
    ): Response<Unit>
}
