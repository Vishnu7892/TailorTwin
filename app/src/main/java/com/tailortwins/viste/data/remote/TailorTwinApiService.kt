package com.tailortwins.viste.data.remote

import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

interface TailorTwinApiService {

    @GET("health")
    suspend fun checkHealth(): Response<HealthResponse>

    @POST("fabric/calculate")
    suspend fun calculateFabric(@Body request: FabricRequest): Response<FabricResponse>

    @POST("patterns/generate")
    suspend fun generatePattern(@Body request: PatternRequest): Response<PatternResponse>

    @POST("patterns/blouse-pdf")
    suspend fun downloadBlousePdf(@Body request: PatternRequest): Response<ResponseBody>

    @POST("patterns/kurta-pdf")
    suspend fun downloadKurtaPdf(@Body request: PatternRequest): Response<ResponseBody>

    @POST("patterns/salwar-pdf")
    suspend fun downloadSalwarPdf(@Body request: PatternRequest): Response<ResponseBody>

    @POST("patterns/pdf")
    suspend fun downloadGenericPdf(@Body request: PatternRequest): Response<ResponseBody>

    @GET("studio/summary/{tailorId}")
    suspend fun getStudioSummary(
        @Path("tailorId") tailorId: String,
        @Header("X-Tailor-Id") xTailorId: String
    ): Response<StudioSummaryResponse>

    @POST("payments/create-order")
    suspend fun createPaymentOrder(@Body request: CreatePaymentOrderApiRequest): Response<CreatePaymentOrderApiResponse>

    @POST("payments/verify")
    suspend fun verifyPayment(@Body request: VerifyPaymentApiRequest): Response<VerifyPaymentApiResponse>

    @POST("ai/predict-measurements")
    suspend fun predictBodyMeasurements(@Body request: PredictMeasurementsApiRequest): Response<PredictMeasurementsApiResponse>

    @POST("ai/verify-correction")
    suspend fun reportTailorCorrection(@Body request: VerifyCorrectionApiRequest): Response<Map<String, Any>>
}
