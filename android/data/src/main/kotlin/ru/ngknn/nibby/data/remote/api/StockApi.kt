package ru.ngknn.nibby.data.remote.api

import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.CancellationCreateDto
import ru.ngknn.nibby.data.remote.dto.CancellationResultDto
import ru.ngknn.nibby.data.remote.dto.ConsumedResultDto
import ru.ngknn.nibby.data.remote.dto.ConsumptionCreateDto
import ru.ngknn.nibby.data.remote.dto.ConsumptionQuoteDto
import ru.ngknn.nibby.data.remote.dto.DispositionCreateDto
import ru.ngknn.nibby.data.remote.dto.DispositionResultDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.dto.PurchaseCreateDto
import ru.ngknn.nibby.data.remote.dto.PurchaseLotDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface StockApi {
    /** GET groups/{groupId}/purchases */
    @GET("groups/{groupId}/purchases")
    suspend fun lots(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
        @Query("stock") stock: String?,
        @Query("q") q: String?,
        @Query("ownerKind") ownerKind: String?,
        @Query("ownerUserId") ownerUserId: String?,
        @Query("mode") mode: String?,
    ): Response<PageDto<PurchaseLotDto>>

    /** POST groups/{groupId}/purchases */
    @POST("groups/{groupId}/purchases")
    suspend fun add(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: PurchaseCreateDto,
    ): Response<PurchaseLotDto>

    /** GET groups/{groupId}/purchases/{lotId} */
    @GET("groups/{groupId}/purchases/{lotId}")
    suspend fun lot(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
    ): Response<PurchaseLotDto>

    /** PATCH groups/{groupId}/purchases/{lotId} */
    @PATCH("groups/{groupId}/purchases/{lotId}")
    suspend fun update(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: JsonObject,
    ): Response<PurchaseLotDto>

    /** DELETE groups/{groupId}/purchases/{lotId} */
    @DELETE("groups/{groupId}/purchases/{lotId}")
    suspend fun delete(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Header("Idempotency-Key") key: String,
        @Query("expectedVersion") expectedVersion: Long,
    ): Response<Unit>

    /** Читает расчет без выполнения команды */
    @GET("groups/{groupId}/purchases/{lotId}/consumptions/preview")
    suspend fun consumptionQuote(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Query("periodId") periodId: String,
        @Query("quantity") quantity: Long,
    ): Response<ConsumptionQuoteDto>

    /** POST groups/{groupId}/purchases/{lotId}/consumptions */
    @POST("groups/{groupId}/purchases/{lotId}/consumptions")
    suspend fun consume(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: ConsumptionCreateDto,
    ): Response<ConsumedResultDto>

    /** POST groups/{groupId}/consumptions/{consumptionId}/cancellation */
    @POST("groups/{groupId}/consumptions/{consumptionId}/cancellation")
    suspend fun cancel(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("consumptionId") consumptionId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: CancellationCreateDto,
    ): Response<CancellationResultDto>

    /** POST groups/{groupId}/purchases/{lotId}/dispositions */
    @POST("groups/{groupId}/purchases/{lotId}/dispositions")
    suspend fun dispose(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("lotId") lotId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: DispositionCreateDto,
    ): Response<DispositionResultDto>
}
