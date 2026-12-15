package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.BuyoutActionDto
import ru.ngknn.nibby.data.remote.dto.BuyoutCreateDto
import ru.ngknn.nibby.data.remote.dto.BuyoutDto
import ru.ngknn.nibby.data.remote.dto.BuyoutResultDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface BuyoutsApi {
    /** POST groups/{groupId}/purchases/{lotId}/buyouts */
    @POST("groups/{groupId}/purchases/{lotId}/buyouts")
    suspend fun propose(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: BuyoutCreateDto,
    ): Response<BuyoutDto>

    /** GET groups/{groupId}/buyouts */
    @GET("groups/{groupId}/buyouts")
    suspend fun buyouts(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
    ): Response<PageDto<BuyoutDto>>

    /** GET groups/{groupId}/buyouts/{buyoutId} */
    @GET("groups/{groupId}/buyouts/{buyoutId}")
    suspend fun buyout(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("buyoutId") buyoutId: String,
    ): Response<BuyoutDto>

    /** POST groups/{groupId}/buyouts/{buyoutId}/actions */
    @POST("groups/{groupId}/buyouts/{buyoutId}/actions")
    suspend fun act(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("buyoutId") buyoutId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: BuyoutActionDto,
    ): Response<BuyoutResultDto>
}
