package com.tailortwins.viste.data.repository

import android.content.Context
import com.tailortwins.viste.data.remote.ApiClient
import com.tailortwins.viste.data.remote.CreatePaymentOrderApiRequest
import com.tailortwins.viste.data.remote.CreatePaymentOrderApiResponse
import com.tailortwins.viste.data.remote.FabricRequest
import com.tailortwins.viste.data.remote.FabricResponse
import com.tailortwins.viste.data.remote.HealthResponse
import com.tailortwins.viste.data.remote.PatternRequest
import com.tailortwins.viste.data.remote.PatternResponse
import com.tailortwins.viste.data.remote.PredictMeasurementsApiRequest
import com.tailortwins.viste.data.remote.PredictMeasurementsApiResponse
import com.tailortwins.viste.data.remote.VerifyCorrectionApiRequest
import com.tailortwins.viste.data.remote.VerifyPaymentApiRequest
import com.tailortwins.viste.data.remote.VerifyPaymentApiResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class BackendRepository(private val context: Context) {

    suspend fun checkHealth(): Result<HealthResponse> = withContext(Dispatchers.IO) {
        try {
            val response = ApiClient.create(context).checkHealth()
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(IllegalStateException("Backend returned HTTP ${response.code()}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun calculateFabric(request: FabricRequest): Result<FabricResponse> = withContext(Dispatchers.IO) {
        try {
            val response = ApiClient.create(context).calculateFabric(request)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(IllegalStateException("Fabric calculation failed (HTTP ${response.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generatePattern(request: PatternRequest): Result<PatternResponse> = withContext(Dispatchers.IO) {
        try {
            val response = ApiClient.create(context).generatePattern(request)
            if (response.isSuccessful && response.body() != null) {
                Result.success(response.body()!!)
            } else {
                Result.failure(IllegalStateException("Pattern generation failed (HTTP ${response.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun downloadPatternPdf(request: PatternRequest): Result<File> = withContext(Dispatchers.IO) {
        try {
            val api = ApiClient.create(context)
            val response = when (request.garment.lowercase()) {
                "blouse" -> api.downloadBlousePdf(request)
                "kurta" -> api.downloadKurtaPdf(request)
                "salwar" -> api.downloadSalwarPdf(request)
                else -> api.downloadGenericPdf(request)
            }
            if (!response.isSuccessful || response.body() == null) {
                return@withContext Result.failure(
                    IllegalStateException("PDF generation failed (HTTP ${response.code()})")
                )
            }

            val dir = File(context.cacheDir, "patterns").apply { mkdirs() }
            val outFile = File(dir, "TailorTwin_${request.garment}_${System.currentTimeMillis()}.pdf")
            response.body()!!.byteStream().use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun createOnlinePaymentOrder(
        orderId: String,
        amountInr: Double,
        customerEmail: String
    ): Result<CreatePaymentOrderApiResponse> = withContext(Dispatchers.IO) {
        try {
            val resp = ApiClient.create(context).createPaymentOrder(
                CreatePaymentOrderApiRequest(orderId = orderId, amountInr = amountInr, customerEmail = customerEmail)
            )
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                val errBody = resp.errorBody()?.string().orEmpty()
                Result.failure(IllegalStateException(errBody.ifBlank { "Payment gateway unavailable (HTTP ${resp.code()})" }))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun verifyOnlinePayment(
        orderId: String,
        razorpayOrderId: String,
        razorpayPaymentId: String,
        razorpaySignature: String
    ): Result<VerifyPaymentApiResponse> = withContext(Dispatchers.IO) {
        try {
            val resp = ApiClient.create(context).verifyPayment(
                VerifyPaymentApiRequest(orderId, razorpayOrderId, razorpayPaymentId, razorpaySignature)
            )
            if (resp.isSuccessful && resp.body()?.verified == true) {
                Result.success(resp.body()!!)
            } else {
                Result.failure(IllegalStateException("Payment verification failed (HTTP ${resp.code()})"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun predictBodyMeasurements(
        heightCm: Double,
        frontImageBase64: String,
        sideImageBase64: String = "",
        garmentType: String = "Custom"
    ): Result<PredictMeasurementsApiResponse> = withContext(Dispatchers.IO) {
        try {
            val resp = ApiClient.create(context).predictBodyMeasurements(
                PredictMeasurementsApiRequest(
                    heightCm = heightCm,
                    frontImageBase64 = frontImageBase64,
                    sideImageBase64 = sideImageBase64,
                    garmentType = garmentType
                )
            )
            if (resp.isSuccessful && resp.body() != null) {
                Result.success(resp.body()!!)
            } else {
                val errBody = resp.errorBody()?.string().orEmpty()
                Result.failure(IllegalStateException(errBody.ifBlank { "AI measurement endpoint error (HTTP ${resp.code()})" }))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun reportTailorCorrection(request: VerifyCorrectionApiRequest): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val resp = ApiClient.create(context).reportTailorCorrection(request)
            if (resp.isSuccessful) Result.success(Unit)
            else Result.failure(IllegalStateException("Correction log HTTP ${resp.code()}"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
