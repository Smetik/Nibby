package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.UserDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface AccountApi {
    /** POST auth/logout */
    @POST("auth/logout")
    suspend fun logout(
        @Tag attempt: RequestAttempt,
    ): Response<Unit>

    /** GET me */
    @GET("me")
    suspend fun me(
        @Tag attempt: RequestAttempt,
    ): Response<UserDto>
}
