package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.HistoryEventDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface HistoryApi {
    /** GET groups/{groupId}/history */
    @GET("groups/{groupId}/history")
    suspend fun events(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
        @Query("lotId") lotId: String?,
        @Query("kind") kind: String?,
        @Query("actorUserId") actorUserId: String?,
        @Query("from") from: String?,
        @Query("to") to: String?,
    ): Response<PageDto<HistoryEventDto>>
}
