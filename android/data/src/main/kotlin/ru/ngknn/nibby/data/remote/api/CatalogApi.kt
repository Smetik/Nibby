package ru.ngknn.nibby.data.remote.api

import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Tag
import ru.ngknn.nibby.data.remote.dto.CatalogProductDto
import ru.ngknn.nibby.data.remote.http.RequestAttempt

/** Маршруты Nibby API */
internal interface CatalogApi {
    /** GET catalog/products/{barcode} */
    @GET("catalog/products/{barcode}")
    suspend fun product(
        @Tag attempt: RequestAttempt,
        @Path("barcode") barcode: String,
    ): Response<CatalogProductDto>
}
