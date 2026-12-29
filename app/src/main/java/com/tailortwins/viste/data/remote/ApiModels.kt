package com.tailortwins.viste.data.remote

import com.google.gson.annotations.SerializedName

data class HealthResponse(
    val status: String = "",
    val service: String = ""
)

data class PatternRequest(
    val garment: String,
    val height: Double,
    val bust: Double,
    val waist: Double,
    val hip: Double,
    val shoulder: Double,
    val sleeve: Double,
    val armhole: Double,
    val neck: Double,
    @SerializedName("upper_arm") val upperArm: Double
)

data class PatternResponse(
    val status: String = "",
    val message: String = "",
    val garment: String = "",
    @SerializedName("measurements_cm") val measurementsCm: Map<String, Double> = emptyMap(),
    @SerializedName("pattern_dimensions_cm") val patternDimensionsCm: Map<String, Double> = emptyMap()
)

data class FabricRequest(
    val garment: String,
    val height: Double,
    val bust: Double,
    val waist: Double,
    val hip: Double,
    @SerializedName("fabric_width") val fabricWidth: Double = 150.0
)

data class FabricResponse(
    val status: String = "",
    val message: String = "",
    val garment: String = "",
    @SerializedName("fabric_width_cm") val fabricWidthCm: Double = 0.0,
    @SerializedName("fabric_required_metres") val fabricRequiredMetres: Double = 0.0
)

data class StudioSummaryResponse(
    val status: String = "",
    @SerializedName("tailor_id") val tailorId: String = "",
    @SerializedName("total_customers") val totalCustomers: Int = 0,
    @SerializedName("total_orders") val totalOrders: Int = 0,
    @SerializedName("delivered_orders") val deliveredOrders: Int = 0,
    @SerializedName("ready_orders") val readyOrders: Int = 0,
    @SerializedName("total_revenue") val totalRevenue: Double = 0.0,
    @SerializedName("received_amount") val receivedAmount: Double = 0.0,
    @SerializedName("pending_amount") val pendingAmount: Double = 0.0,
    @SerializedName("low_stock_count") val lowStockCount: Int = 0
)

data class CreatePaymentOrderApiRequest(
    @SerializedName("order_id") val orderId: String,
    @SerializedName("amount_inr") val amountInr: Double,
    val currency: String = "INR",
    @SerializedName("customer_email") val customerEmail: String = ""
)

data class CreatePaymentOrderApiResponse(
    val status: String = "",
    @SerializedName("key_id") val keyId: String = "",
    @SerializedName("razorpay_order_id") val razorpayOrderId: String = "",
    @SerializedName("amount_paise") val amountPaise: Int = 0,
    val currency: String = "INR"
)

data class VerifyPaymentApiRequest(
    @SerializedName("order_id") val orderId: String,
    @SerializedName("razorpay_order_id") val razorpayOrderId: String,
    @SerializedName("razorpay_payment_id") val razorpayPaymentId: String,
    @SerializedName("razorpay_signature") val razorpaySignature: String
)

data class VerifyPaymentApiResponse(
    val status: String = "",
    val verified: Boolean = false,
    @SerializedName("order_id") val orderId: String = "",
    @SerializedName("transaction_id") val transactionId: String = ""
)

data class PredictMeasurementsApiRequest(
    @SerializedName("height_cm") val heightCm: Double,
    @SerializedName("front_image_base64") val frontImageBase64: String,
    @SerializedName("side_image_base64") val sideImageBase64: String = "",
    @SerializedName("garment_type") val garmentType: String = "Custom"
)

data class PredictMeasurementsApiResponse(
    val status: String = "",
    @SerializedName("model_version") val modelVersion: String = "",
    val unit: String = "cm",
    @SerializedName("side_view_calibrated") val sideViewCalibrated: Boolean = false,
    @SerializedName("overall_confidence") val overallConfidence: Double = 0.0,
    @SerializedName("measurements_cm") val measurementsCm: Map<String, Double> = emptyMap(),
    @SerializedName("confidence_values") val confidenceValues: Map<String, Double> = emptyMap(),
    @SerializedName("error_ranges_cm") val errorRangesCm: Map<String, Double> = emptyMap(),
    val warnings: List<String> = emptyList(),
    @SerializedName("verification_required") val verificationRequired: Boolean = true
)

data class VerifyCorrectionApiRequest(
    @SerializedName("measurement_id") val measurementId: String,
    @SerializedName("customer_id") val customerId: String,
    @SerializedName("tailor_id") val tailorId: String,
    @SerializedName("order_id") val orderId: String = "",
    @SerializedName("original_ai_cm") val originalAiCm: Map<String, Double> = emptyMap(),
    @SerializedName("corrected_tape_cm") val correctedTapeCm: Map<String, Double> = emptyMap(),
    @SerializedName("verification_status") val verificationStatus: String = "Verified by Tailor",
    val notes: String = ""
)
