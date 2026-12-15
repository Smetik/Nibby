package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.DebtDecisionDto
import ru.ngknn.nibby.data.remote.dto.DebtDetailsDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationCreateDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationDto
import ru.ngknn.nibby.data.remote.dto.DebtOperationResultDto
import ru.ngknn.nibby.data.remote.dto.DebtPairDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface DebtsApi {
    /** GET groups/{groupId}/debts */
    @GET("groups/{groupId}/debts")
    suspend fun debts(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
    ): Response<PageDto<DebtPairDto>>

    /** GET groups/{groupId}/debts/{otherUserId} */
    @GET("groups/{groupId}/debts/{otherUserId}")
    suspend fun debt(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("otherUserId") otherUserId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
    ): Response<DebtDetailsDto>

    /** POST groups/{groupId}/debt-operations */
    @POST("groups/{groupId}/debt-operations")
    suspend fun submit(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DebtOperationCreateDto,
    ): Response<DebtOperationResultDto>

    /** GET groups/{groupId}/debt-operations */
    @GET("groups/{groupId}/debt-operations")
    suspend fun operations(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
        @Query("otherUserId") otherUserId: String?,
        @Query("kind") kind: String?,
        @Query("state") state: String?,
    ): Response<PageDto<DebtOperationDto>>

    /** GET groups/{groupId}/debt-operations/{operationId} */
    @GET("groups/{groupId}/debt-operations/{operationId}")
    suspend fun operation(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("operationId") operationId: String,
    ): Response<DebtOperationResultDto>

    /** POST groups/{groupId}/debt-operations/{operationId}/decision */
    @POST("groups/{groupId}/debt-operations/{operationId}/decision")
    suspend fun decide(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("operationId") operationId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DebtDecisionDto,
    ): Response<DebtOperationResultDto>
}
