package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.AdminTransferDto
import ru.ngknn.nibby.data.remote.dto.ExitConditionsDto
import ru.ngknn.nibby.data.remote.dto.GroupCreateDto
import ru.ngknn.nibby.data.remote.dto.GroupDetailsDto
import ru.ngknn.nibby.data.remote.dto.GroupDto
import ru.ngknn.nibby.data.remote.dto.InvitationDto
import ru.ngknn.nibby.data.remote.dto.JoinRequestDto
import ru.ngknn.nibby.data.remote.dto.MembershipDto
import ru.ngknn.nibby.data.remote.dto.PageDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface GroupsApi {
    /** GET groups */
    @GET("groups")
    suspend fun groups(
        @Tag attempt: RequestAttempt,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
    ): Response<PageDto<GroupDto>>

    /** POST groups */
    @POST("groups")
    suspend fun create(
        @Tag attempt: RequestAttempt,
        @Header("Idempotency-Key") key: String,
        @Body body: GroupCreateDto,
    ): Response<GroupDto>

    /** POST groups/join */
    @POST("groups/join")
    suspend fun join(
        @Tag attempt: RequestAttempt,
        @Header("Idempotency-Key") key: String,
        @Body body: JoinRequestDto,
    ): Response<MembershipDto>

    /** GET groups/{groupId} */
    @GET("groups/{groupId}")
    suspend fun group(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
    ): Response<GroupDetailsDto>

    /** DELETE groups/{groupId} */
    @DELETE("groups/{groupId}")
    suspend fun delete(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
    ): Response<Unit>

    /** GET groups/{groupId}/members */
    @GET("groups/{groupId}/members")
    suspend fun members(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Query("limit") limit: Int,
        @Query("offset") offset: Int,
        @Query("state") state: String?,
    ): Response<PageDto<MembershipDto>>

    /** POST groups/{groupId}/invitation/rotate */
    @POST("groups/{groupId}/invitation/rotate")
    suspend fun rotateInvitation(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
    ): Response<InvitationDto>

    /** POST groups/{groupId}/admin-transfer */
    @POST("groups/{groupId}/admin-transfer")
    suspend fun transferAdmin(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: AdminTransferDto,
    ): Response<GroupDto>

    /** GET groups/{groupId}/exit-conditions */
    @GET("groups/{groupId}/exit-conditions")
    suspend fun exitConditions(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
    ): Response<ExitConditionsDto>

    /** POST groups/{groupId}/leave */
    @POST("groups/{groupId}/leave")
    suspend fun leave(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Header("Idempotency-Key") key: String,
    ): Response<Unit>

    /** DELETE groups/{groupId}/members/{userId} */
    @DELETE("groups/{groupId}/members/{userId}")
    suspend fun exclude(
        @Tag attempt: RequestAttempt,
        @Path("groupId") groupId: String,
        @Path("userId") userId: String,
        @Header("Idempotency-Key") key: String,
    ): Response<Unit>
}
