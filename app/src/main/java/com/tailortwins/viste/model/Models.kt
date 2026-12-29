package com.tailortwins.viste.model

import java.io.Serializable

data class UserProfile(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = ROLE_TAILOR,
    val studioName: String = "",
    val photoBase64: String = "",
    val savedAddresses: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun isTailor(): Boolean = role.equals(ROLE_TAILOR, ignoreCase = true)
    fun isCustomer(): Boolean = role.equals(ROLE_CUSTOMER, ignoreCase = true)
    fun isAdmin(): Boolean = role.equals(ROLE_ADMIN, ignoreCase = true)

    fun toMap(): Map<String, Any> = mapOf(
        "uid" to uid,
        "fullName" to fullName,
        "email" to email,
        "phone" to phone,
        "role" to role,
        "studioName" to studioName,
        "photoBase64" to photoBase64,
        "savedAddresses" to savedAddresses,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )

    companion object {
        const val ROLE_TAILOR = "tailor"
        const val ROLE_CUSTOMER = "customer"
        const val ROLE_ADMIN = "admin"
    }
}

data class TailorStudioProfile(
    val tailorId: String = "",
    val tailorName: String = "",
    val studioName: String = "TailorTwin Studio",
    val phone: String = "",
    val email: String = "",
    val studioAddress: String = "",
    val shopLocation: String = "",
    val experienceYears: Int = 5,
    val specialization: String = "Bespoke Blouse, Bridal, Kurta & Formal Suits",
    val garmentCategories: List<String> = listOf("Blouse", "Salwar", "Kurta", "Shirt", "Trousers", "Lehenga"),
    val baseStitchingCharge: Double = 650.0,
    val availableForOrders: Boolean = true,
    val isVerified: Boolean = false,
    val averageRating: Double = 0.0,
    val reviewCount: Int = 0,
    val portfolioSummary: String = "",
    val logoBase64: String = "",
    val workingHours: String = "10:00 AM - 8:00 PM (Mon - Sat)",
    val servicesOffered: String = "Bespoke Stitching, Alterations, Embroidery, Pattern Drafting",
    val defaultCurrency: String = "₹",
    val measurementUnit: String = BodyMeasurement.UNIT_INCHES,
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "tailorId" to tailorId,
        "tailorName" to tailorName,
        "studioName" to studioName,
        "phone" to phone,
        "email" to email,
        "studioAddress" to studioAddress,
        "shopLocation" to shopLocation.ifBlank { studioAddress },
        "experienceYears" to experienceYears,
        "specialization" to specialization,
        "garmentCategories" to garmentCategories,
        "baseStitchingCharge" to baseStitchingCharge,
        "availableForOrders" to availableForOrders,
        "isVerified" to isVerified,
        "averageRating" to averageRating,
        "reviewCount" to reviewCount,
        "portfolioSummary" to portfolioSummary,
        "logoBase64" to logoBase64,
        "workingHours" to workingHours,
        "servicesOffered" to servicesOffered,
        "defaultCurrency" to defaultCurrency,
        "measurementUnit" to measurementUnit,
        "updatedAt" to updatedAt
    )
}

data class Customer(
    val customerId: String = "",
    val fullName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val notes: String = "",
    val photoBase64: String = "",
    val ownerId: String = "",
    val tailorId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "customerId" to customerId,
        "fullName" to fullName,
        "phone" to phone,
        "email" to email,
        "address" to address,
        "notes" to notes,
        "photoBase64" to photoBase64,
        "ownerId" to ownerId,
        "tailorId" to tailorId.ifBlank { ownerId },
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )
}

data class MeasurementFieldSpec(
    val key: String,
    val label: String,
    val required: Boolean = true
) : Serializable

enum class GarmentCategory(
    val id: String,
    val displayName: String,
    val fields: List<MeasurementFieldSpec>,
    val supportsCustomName: Boolean = false
) {
    BLOUSE(
        id = "blouse",
        displayName = "Blouse / Saree Blouse",
        fields = listOf(
            MeasurementFieldSpec("bust", "Bust"),
            MeasurementFieldSpec("underbust", "Underbust", required = false),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("blouseLength", "Blouse Length"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length"),
            MeasurementFieldSpec("armhole", "Armhole"),
            MeasurementFieldSpec("frontNeckDepth", "Front Neck Depth", required = false),
            MeasurementFieldSpec("backNeckDepth", "Back Neck Depth", required = false),
            MeasurementFieldSpec("neck", "Neck Round", required = false)
        )
    ),
    SALWAR_CHURIDAR(
        id = "salwar",
        displayName = "Salwar Suit / Churidar / Kurti",
        fields = listOf(
            MeasurementFieldSpec("bust", "Bust"),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("hip", "Hip"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length"),
            MeasurementFieldSpec("armhole", "Armhole", required = false),
            MeasurementFieldSpec("topLength", "Top / Kurti Length"),
            MeasurementFieldSpec("bottomLength", "Bottom Length"),
            MeasurementFieldSpec("inseam", "Inseam", required = false),
            MeasurementFieldSpec("neck", "Neck Measurement", required = false)
        )
    ),
    KURTA_PYJAMA(
        id = "kurta",
        displayName = "Kurta / Sherwani & Pyjama",
        fields = listOf(
            MeasurementFieldSpec("bust", "Chest / Bust"),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("hip", "Hip"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length"),
            MeasurementFieldSpec("armhole", "Armhole", required = false),
            MeasurementFieldSpec("topLength", "Top / Kurta Length"),
            MeasurementFieldSpec("bottomLength", "Bottom / Pyjama Length"),
            MeasurementFieldSpec("inseam", "Inseam", required = false),
            MeasurementFieldSpec("neck", "Collar / Neck", required = false)
        )
    ),
    SHIRT(
        id = "shirt",
        displayName = "Shirt / T-Shirt / Suit",
        fields = listOf(
            MeasurementFieldSpec("bust", "Chest"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("neck", "Neck"),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("shirtLength", "Shirt Length"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length"),
            MeasurementFieldSpec("armhole", "Armhole"),
            MeasurementFieldSpec("upperArm", "Upper Arm", required = false),
            MeasurementFieldSpec("elbow", "Elbow", required = false),
            MeasurementFieldSpec("cuff", "Wrist / Cuff", required = false),
            MeasurementFieldSpec("backWidth", "Back Width", required = false)
        )
    ),
    BLAZER(
        id = "blazer",
        displayName = "Blazer / Coat / Jacket",
        fields = listOf(
            MeasurementFieldSpec("bust", "Chest"),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("backWidth", "Back Width"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length"),
            MeasurementFieldSpec("armhole", "Armhole"),
            MeasurementFieldSpec("shirtLength", "Front Length", required = false),
            MeasurementFieldSpec("wrist", "Wrist", required = false)
        )
    ),
    TROUSERS(
        id = "trousers",
        displayName = "Pants / Trousers / Jeans",
        fields = listOf(
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("hip", "Hip"),
            MeasurementFieldSpec("thigh", "Thigh"),
            MeasurementFieldSpec("knee", "Knee", required = false),
            MeasurementFieldSpec("inseam", "Inseam"),
            MeasurementFieldSpec("outseam", "Outseam"),
            MeasurementFieldSpec("bottomLength", "Full Length"),
            MeasurementFieldSpec("rise", "Rise", required = false),
            MeasurementFieldSpec("bottomWidth", "Bottom Opening", required = false)
        )
    ),
    SKIRT_LEHENGA(
        id = "lehenga",
        displayName = "Skirt / Lehenga / Palazzo",
        fields = listOf(
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("hip", "Hip"),
            MeasurementFieldSpec("bottomLength", "Skirt / Lehenga Length"),
            MeasurementFieldSpec("flare", "Flare / Ghera", required = false)
        )
    ),
    DRESS(
        id = "dress",
        displayName = "Dress / Gown / Anarkali / Frock",
        fields = listOf(
            MeasurementFieldSpec("bust", "Bust"),
            MeasurementFieldSpec("waist", "Waist"),
            MeasurementFieldSpec("hip", "Hip"),
            MeasurementFieldSpec("shoulder", "Shoulder"),
            MeasurementFieldSpec("topLength", "Dress Length"),
            MeasurementFieldSpec("sleeveLength", "Sleeve Length", required = false),
            MeasurementFieldSpec("armhole", "Armhole", required = false)
        )
    ),
    CUSTOM(
        id = "custom",
        displayName = "Other Custom Garment / Uniform",
        supportsCustomName = true,
        fields = listOf(
            MeasurementFieldSpec("bust", "Chest / Bust", required = false),
            MeasurementFieldSpec("waist", "Waist", required = false),
            MeasurementFieldSpec("hip", "Hip", required = false),
            MeasurementFieldSpec("shoulder", "Shoulder / Breadth", required = false),
            MeasurementFieldSpec("sleeveLength", "Sleeve / Arm Length", required = false),
            MeasurementFieldSpec("armhole", "Armhole", required = false),
            MeasurementFieldSpec("bicep", "Bicep Circumference", required = false),
            MeasurementFieldSpec("forearm", "Forearm Circumference", required = false),
            MeasurementFieldSpec("wrist", "Wrist Circumference", required = false),
            MeasurementFieldSpec("thigh", "Thigh Circumference", required = false),
            MeasurementFieldSpec("calf", "Calf Circumference", required = false),
            MeasurementFieldSpec("ankle", "Ankle Circumference", required = false),
            MeasurementFieldSpec("blouseLength", "Blouse Length", required = false),
            MeasurementFieldSpec("topLength", "Top Length", required = false),
            MeasurementFieldSpec("bottomLength", "Leg / Bottom Length", required = false),
            MeasurementFieldSpec("shoulderToCrotch", "Shoulder-to-Crotch", required = false),
            MeasurementFieldSpec("inseam", "Inseam", required = false),
            MeasurementFieldSpec("neck", "Neck Measurement", required = false)
        )
    );

    companion object {
        fun fromNameOrId(value: String?): GarmentCategory {
            if (value.isNullOrBlank()) return BLOUSE
            val norm = value.trim().lowercase()
            return when {
                norm.contains("blouse") -> BLOUSE
                norm.contains("salwar") || norm.contains("churidar") || norm.contains("kurti") ||
                    norm.contains("kameez") -> SALWAR_CHURIDAR
                norm.contains("kurta") || norm.contains("pyjama") || norm.contains("sherwani") ||
                    norm.contains("dhoti") -> KURTA_PYJAMA
                norm.contains("blazer") || norm.contains("coat") || norm.contains("jacket") -> BLAZER
                norm.contains("shirt") || norm.contains("suit") || norm.contains("waistcoat") -> SHIRT
                norm.contains("trouser") || norm.contains("pant") || norm.contains("jean") ||
                    norm.contains("short") || norm.contains("legging") -> TROUSERS
                norm.contains("skirt") || norm.contains("lehenga") || norm.contains("palazzo") -> SKIRT_LEHENGA
                norm.contains("dress") || norm.contains("gown") || norm.contains("anarkali") ||
                    norm.contains("frock") -> DRESS
                else -> CUSTOM
            }
        }

        fun displayLabels(): List<String> = entries.map { it.displayName }
    }
}

data class BodyMeasurement(
    val measurementId: String = "",
    val profileName: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val garmentType: String = GarmentCategory.BLOUSE.displayName,
    val unit: String = UNIT_CM,
    val heightCm: Double = 0.0,
    val fields: Map<String, Double> = emptyMap(),
    val aiEstimatedFields: Map<String, Double> = emptyMap(),
    val confidenceValues: Map<String, Double> = emptyMap(),
    val errorRanges: Map<String, Double> = emptyMap(),
    val correctedMeasurements: Map<String, Double> = emptyMap(),
    val customFields: Map<String, Double> = emptyMap(),
    val captureMode: String = "Manual",
    val measurementSource: String = "Manual",
    val modelVersion: String = "",
    val aiConfidence: Double = 0.0,
    val calibrationNote: String = "",
    val frontPhotoBase64: String = "",
    val sidePhotoBase64: String = "",
    val frontPhotoUrl: String = "",
    val sidePhotoUrl: String = "",
    val assignedOrderId: String = "",
    val customerConfirmed: Boolean = false,
    val tailorVerificationStatus: String = "Pending Review",
    val tailorFeedback: String = "",
    val notes: String = "",
    val ownerId: String = "",
    val tailorId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toSummaryString(): String {
        val parts = mutableListOf<String>()
        val labels = mapOf(
            "height" to "Height",
            "bust" to "Bust/Chest",
            "chest" to "Chest",
            "underbust" to "Underbust",
            "waist" to "Waist",
            "hip" to "Hip",
            "shoulder" to "Shoulder",
            "shoulderBreadth" to "Shoulder Breadth",
            "sleeveLength" to "Sleeve",
            "armLength" to "Arm Length",
            "armhole" to "Armhole",
            "bicep" to "Bicep",
            "forearm" to "Forearm",
            "wrist" to "Wrist",
            "upperArm" to "Upper Arm",
            "backWidth" to "Back Width",
            "blouseLength" to "Blouse Len",
            "topLength" to "Top/Dress Len",
            "bottomLength" to "Bottom/Full Len",
            "legLength" to "Leg Length",
            "shoulderToCrotch" to "Shoulder-Crotch",
            "inseam" to "Inseam",
            "outseam" to "Outseam",
            "thigh" to "Thigh",
            "knee" to "Knee",
            "calf" to "Calf",
            "ankle" to "Ankle",
            "bottomWidth" to "Bottom Opening",
            "rise" to "Rise",
            "shirtLength" to "Shirt Len",
            "cuff" to "Cuff",
            "flare" to "Flare",
            "frontNeckDepth" to "Front Neck",
            "backNeckDepth" to "Back Neck",
            "neck" to "Neck"
        )
        fields.forEach { (k, v) ->
            val label = labels[k] ?: k
            parts.add("$label: ${formatMeasure(v)} $unit")
        }
        customFields.forEach { (k, v) ->
            parts.add("$k: ${formatMeasure(v)} $unit")
        }
        return if (parts.isEmpty()) "No measurement values" else parts.joinToString(" • ")
    }

    fun toMap(): Map<String, Any> = mapOf(
        "measurementId" to measurementId,
        "profileName" to profileName,
        "customerId" to customerId,
        "customerUid" to customerId,
        "customerName" to customerName,
        "garmentType" to garmentType,
        "unit" to unit,
        "heightCm" to heightCm,
        "fields" to fields,
        "measurementValues" to fields,
        "aiEstimatedFields" to aiEstimatedFields,
        "originalAIEstimates" to aiEstimatedFields,
        "confidenceValues" to confidenceValues,
        "errorRanges" to errorRanges,
        "correctedMeasurements" to correctedMeasurements,
        "customFields" to customFields,
        "captureMode" to captureMode,
        "measurementSource" to measurementSource,
        "modelVersion" to modelVersion,
        "aiConfidence" to aiConfidence,
        "calibrationNote" to calibrationNote,
        "frontPhotoBase64" to frontPhotoBase64,
        "sidePhotoBase64" to sidePhotoBase64,
        "frontPhotoUrl" to frontPhotoUrl,
        "sidePhotoUrl" to sidePhotoUrl,
        "assignedOrderId" to assignedOrderId,
        "customerConfirmed" to customerConfirmed,
        "tailorVerificationStatus" to tailorVerificationStatus,
        "verificationStatus" to tailorVerificationStatus,
        "tailorFeedback" to tailorFeedback,
        "notes" to notes,
        "ownerId" to ownerId,
        "tailorId" to tailorId,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )

    companion object {
        const val UNIT_INCHES = "in"
        const val UNIT_CM = "cm"

        private fun formatMeasure(v: Double): String {
            return if (v % 1.0 == 0.0) v.toInt().toString() else String.format("%.1f", v)
        }
    }
}

data class StatusHistoryEntry(
    val previousStatus: String = "",
    val newStatus: String = "",
    val updatedByUid: String = "",
    val updatedByRole: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val notes: String = ""
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "previousStatus" to previousStatus,
        "newStatus" to newStatus,
        "updatedByUid" to updatedByUid,
        "updatedByRole" to updatedByRole,
        "timestamp" to timestamp,
        "notes" to notes
    )
}

data class DelayRecord(
    val previousDeliveryDate: Long = 0L,
    val revisedDeliveryDate: Long = 0L,
    val reason: String = "",
    val updatedByUid: String = "",
    val timestamp: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "previousDeliveryDate" to previousDeliveryDate,
        "revisedDeliveryDate" to revisedDeliveryDate,
        "reason" to reason,
        "updatedByUid" to updatedByUid,
        "timestamp" to timestamp
    )
}

enum class OrderStatus(val label: String) {
    OPEN("OPEN"),
    ACCEPTED("ACCEPTED"),
    MEASUREMENT_CONFIRMED("MEASUREMENT CONFIRMED"),
    CUTTING("CUTTING"),
    STITCHING("STITCHING"),
    READY("READY"),
    OUT_FOR_DELIVERY("OUT FOR DELIVERY"),
    DELIVERED("DELIVERED"),
    PENDING("Order Received"),
    CONFIRMED("Order Accepted"),
    MEASUREMENTS_PENDING("Measurement Verification"),
    FABRIC_PENDING("Fabric Confirmation"),
    IN_PROGRESS("Stitching in Progress"),
    TRIAL_PENDING("Quality Checking"),
    ALTERATION("Alteration"),
    DISPATCHED("Dispatched"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    fun isWorkInProgress(): Boolean = this in setOf(
        ACCEPTED, CONFIRMED, MEASUREMENT_CONFIRMED, MEASUREMENTS_PENDING, FABRIC_PENDING, CUTTING, STITCHING, IN_PROGRESS, TRIAL_PENDING, ALTERATION
    )

    fun isOpenOrder(): Boolean = this != DELIVERED && this != COMPLETED && this != CANCELLED

    fun isCompletedForReview(): Boolean = this == DELIVERED || this == COMPLETED

    companion object {
        fun productionStages(): List<OrderStatus> = listOf(
            OPEN, ACCEPTED, MEASUREMENT_CONFIRMED, CUTTING, STITCHING, READY, OUT_FOR_DELIVERY, DELIVERED
        )

        /** 10-step customer & tailor tracking timeline milestones. */
        fun timeline10Steps(): List<Pair<String, String>> = listOf(
            "Order Placed" to "Your custom tailoring order has been placed.",
            "Order Accepted" to "An assigned tailor accepted your order.",
            "Measurements Completed" to "Body measurements verified for stitching.",
            "Pattern Generated" to "Garment pattern blueprint prepared.",
            "Stitching Started" to "Fabric cutting & initial stitching began.",
            "Stitching In Progress" to "Tailor is stitching your garment.",
            "Quality Checking" to "Trial, fit & seam quality inspection.",
            "Ready for Delivery" to "Garment ironed, packed & ready.",
            "Out for Delivery" to "Garment is out for delivery / pickup.",
            "Delivered" to "Order delivered and completed."
        )

        fun fromLabel(label: String?): OrderStatus {
            val norm = label?.trim().orEmpty()
            return when {
                norm.equals("OPEN", true) || norm.equals("AVAILABLE", true) || norm.equals("OPEN / AVAILABLE", true) -> OPEN
                norm.equals("ACCEPTED", true) -> ACCEPTED
                norm.equals("MEASUREMENT CONFIRMED", true) -> MEASUREMENT_CONFIRMED
                norm.equals("STITCHING", true) -> STITCHING
                norm.equals("OUT FOR DELIVERY", true) -> OUT_FOR_DELIVERY
                norm.equals("Pending", true) || norm.equals("New Order", true) ||
                    norm.equals("Order Received", true) -> PENDING
                norm.equals("Confirmed", true) || norm.equals("Order Accepted", true) -> CONFIRMED
                norm.equals("Measurements Pending", true) || norm.equals("Measurement Verification", true) -> MEASUREMENTS_PENDING
                norm.equals("Fabric Pending", true) || norm.equals("Fabric Confirmation", true) -> FABRIC_PENDING
                norm.equals("Cutting", true) || norm.equals("Cutting Started", true) -> CUTTING
                norm.equals("In Progress", true) || norm.equals("Stitching in Progress", true) -> IN_PROGRESS
                norm.equals("Trial Pending", true) || norm.equals("Quality Checking", true) -> TRIAL_PENDING
                norm.equals("Ready", true) || norm.equals("Ready for Delivery", true) -> READY
                else -> entries.firstOrNull { it.label.equals(norm, ignoreCase = true) } ?: OPEN
            }
        }

        fun allLabels(): List<String> = (productionStages() + listOf(TRIAL_PENDING, ALTERATION, COMPLETED, CANCELLED)).distinct().map { it.label }
    }
}

enum class DeliveryStatus(val label: String) {
    SCHEDULED("Scheduled"),
    PACKED("Packed"),
    DISPATCHED("Dispatched"),
    OUT_FOR_DELIVERY("Out for Delivery"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    companion object {
        fun fromLabel(label: String?): DeliveryStatus {
            return entries.firstOrNull { it.label.equals(label?.trim(), ignoreCase = true) }
                ?: SCHEDULED
        }

        fun allLabels(): List<String> = entries.map { it.label }
    }
}

data class OrderItem(
    val itemId: String = "",
    val garmentType: String = "",
    val quantity: Int = 1,
    val price: Double = 0.0,
    val color: String = "",
    val fabricNotes: String = "",
    val measurementId: String = "",
    val measurementsSummary: String = "",
    val notes: String = ""
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "itemId" to itemId,
        "garmentType" to garmentType,
        "quantity" to quantity,
        "price" to price,
        "color" to color,
        "fabricNotes" to fabricNotes,
        "measurementId" to measurementId,
        "measurementsSummary" to measurementsSummary,
        "notes" to notes
    )
}

data class TailoringOrder(
    val orderId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val customerEmail: String = "",
    val assignedTailorId: String = "",
    val selectedTailorId: String = "",
    val tailorName: String = "",
    val shopName: String = "",
    val tailorContact: String = "",
    val acceptStatus: String = "OPEN",
    val acceptedAt: Long = 0L,
    val garmentType: String = GarmentCategory.BLOUSE.displayName,
    val garmentSection: String = "Women",
    val items: List<OrderItem> = emptyList(),
    val fabricSupplyMode: String = "Supplied by Tailor",
    val fabricName: String = "",
    val fabricDetails: String = "",
    val colorPreference: String = "",
    val neckDesign: String = "",
    val collarDesign: String = "",
    val sleeveStyle: String = "",
    val buttonDesign: String = "",
    val pocketStyle: String = "",
    val cuffStyle: String = "",
    val fittingStyle: String = "Regular Fit",
    val embroideryStyle: String = "",
    val borderDesign: String = "",
    val designRequirements: String = "",
    val designRefIds: List<String> = emptyList(),
    val designRefSummary: String = "",
    val referencePhotosBase64: List<String> = emptyList(),
    val frontPhotoBase64: String = "",
    val sidePhotoBase64: String = "",
    val frontPhotoUrl: String = "",
    val sidePhotoUrl: String = "",
    val patternPdfUrl: String = "",
    val measurementId: String = "",
    val measurementsSummary: String = "",
    val measurementSnapshot: Map<String, Double> = emptyMap(),
    val measurementAiSnapshot: Map<String, Double> = emptyMap(),
    val measurementConfidenceSnapshot: Map<String, Double> = emptyMap(),
    val measurementErrorRanges: Map<String, Double> = emptyMap(),
    val measurementModelVersion: String = "",
    val customerConfirmedMeasurements: Boolean = false,
    val measurementVerifiedStatus: String = "Pending Tailor Verification",
    val measurementUnit: String = BodyMeasurement.UNIT_CM,
    val specialInstructions: String = "",
    val deliveryAddress: String = "",
    val deliveryInstructions: String = "",
    val deliveryLat: Double = 0.0,
    val deliveryLng: Double = 0.0,
    val locationConfirmed: Boolean = false,
    val orderDate: Long = System.currentTimeMillis(),
    val trialDate: Long = 0L,
    val previousDeliveryDate: Long = 0L,
    val expectedDeliveryDate: Long = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000,
    val delayReason: String = "",
    val delayHistory: List<DelayRecord> = emptyList(),
    val fabricCost: Double = 0.0,
    val stitchingCost: Double = 0.0,
    val additionalCharges: Double = 0.0,
    val deliveryFee: Double = 0.0,
    val taxAmount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val advanceAmount: Double = 0.0,
    val remainingAmount: Double = 0.0,
    val paymentStatus: String = "Pending",
    val paymentTransactionId: String = "",
    val paymentGateway: String = "",
    val status: String = OrderStatus.OPEN.label,
    val statusHistory: List<StatusHistoryEntry> = emptyList(),
    val deliveryStatus: String = DeliveryStatus.SCHEDULED.label,
    val deliveryNotes: String = "",
    val priority: String = "Normal",
    val assignedStaffName: String = "",
    val reviewSubmitted: Boolean = false,
    val ownerId: String = "",
    val tailorId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "orderId" to orderId,
        "customerId" to customerId,
        "customerUid" to customerId,
        "customerName" to customerName,
        "customerPhone" to customerPhone,
        "customerEmail" to customerEmail,
        "assignedTailorId" to assignedTailorId,
        "selectedTailorId" to selectedTailorId,
        "tailorName" to tailorName,
        "shopName" to shopName,
        "tailorContact" to tailorContact,
        "acceptStatus" to acceptStatus,
        "acceptedAt" to acceptedAt,
        "garmentType" to garmentType,
        "garmentSection" to garmentSection,
        "items" to items.map { it.toMap() },
        "fabricSupplyMode" to fabricSupplyMode,
        "fabricName" to fabricName,
        "fabricDetails" to fabricDetails,
        "colorPreference" to colorPreference,
        "neckDesign" to neckDesign,
        "collarDesign" to collarDesign,
        "sleeveStyle" to sleeveStyle,
        "buttonDesign" to buttonDesign,
        "pocketStyle" to pocketStyle,
        "cuffStyle" to cuffStyle,
        "fittingStyle" to fittingStyle,
        "embroideryStyle" to embroideryStyle,
        "borderDesign" to borderDesign,
        "designRequirements" to designRequirements,
        "designRefIds" to designRefIds,
        "designRefSummary" to designRefSummary,
        "referencePhotosBase64" to referencePhotosBase64,
        "frontPhotoBase64" to frontPhotoBase64,
        "sidePhotoBase64" to sidePhotoBase64,
        "frontPhotoUrl" to frontPhotoUrl,
        "sidePhotoUrl" to sidePhotoUrl,
        "patternPdfUrl" to patternPdfUrl,
        "measurementId" to measurementId,
        "measurementsSummary" to measurementsSummary,
        "measurementSnapshot" to measurementSnapshot,
        "measurementAiSnapshot" to measurementAiSnapshot,
        "measurementConfidenceSnapshot" to measurementConfidenceSnapshot,
        "measurementErrorRanges" to measurementErrorRanges,
        "measurementModelVersion" to measurementModelVersion,
        "customerConfirmedMeasurements" to customerConfirmedMeasurements,
        "measurementVerifiedStatus" to measurementVerifiedStatus,
        "measurementUnit" to measurementUnit,
        "specialInstructions" to specialInstructions,
        "deliveryAddress" to deliveryAddress,
        "deliveryInstructions" to deliveryInstructions,
        "deliveryLat" to deliveryLat,
        "deliveryLng" to deliveryLng,
        "locationConfirmed" to locationConfirmed,
        "orderDate" to orderDate,
        "trialDate" to trialDate,
        "previousDeliveryDate" to previousDeliveryDate,
        "expectedDeliveryDate" to expectedDeliveryDate,
        "delayReason" to delayReason,
        "delayHistory" to delayHistory.map { it.toMap() },
        "fabricCost" to fabricCost,
        "stitchingCost" to stitchingCost,
        "additionalCharges" to additionalCharges,
        "deliveryFee" to deliveryFee,
        "taxAmount" to taxAmount,
        "discountAmount" to discountAmount,
        "totalAmount" to totalAmount,
        "advanceAmount" to advanceAmount,
        "remainingAmount" to remainingAmount,
        "paymentStatus" to paymentStatus,
        "paymentTransactionId" to paymentTransactionId,
        "paymentGateway" to paymentGateway,
        "status" to status,
        "statusHistory" to statusHistory.map { it.toMap() },
        "deliveryStatus" to deliveryStatus,
        "deliveryNotes" to deliveryNotes,
        "priority" to priority,
        "assignedStaffName" to assignedStaffName,
        "reviewSubmitted" to reviewSubmitted,
        "ownerId" to ownerId,
        "tailorId" to tailorId,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )
}

data class PaymentRecord(
    val paymentId: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerEmail: String = "",
    val amount: Double = 0.0,
    val paymentDate: Long = System.currentTimeMillis(),
    val paymentMethod: String = "Cash",
    val paymentStatus: String = "Paid",
    val transactionId: String = "",
    val verifiedByBackend: Boolean = false,
    val notes: String = "",
    val ownerId: String = "",
    val tailorId: String = ""
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "paymentId" to paymentId,
        "orderId" to orderId,
        "customerId" to customerId,
        "customerName" to customerName,
        "customerEmail" to customerEmail,
        "amount" to amount,
        "paymentDate" to paymentDate,
        "paymentMethod" to paymentMethod,
        "paymentStatus" to paymentStatus,
        "transactionId" to transactionId,
        "verifiedByBackend" to verifiedByBackend,
        "notes" to notes,
        "ownerId" to ownerId,
        "tailorId" to tailorId.ifBlank { ownerId }
    )
}

data class ChatConversation(
    val conversationId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val tailorId: String = "",
    val tailorName: String = "",
    val orderId: String = "",
    val garmentType: String = "",
    val lastMessage: String = "",
    val lastMessageAt: Long = 0L,
    val lastSenderId: String = "",
    val participants: List<String> = emptyList(),
    val unreadCounts: Map<String, Int> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun unreadFor(uid: String): Int = unreadCounts[uid] ?: 0

    fun toMap(): Map<String, Any> = mapOf(
        "conversationId" to conversationId,
        "customerId" to customerId,
        "customerName" to customerName,
        "tailorId" to tailorId,
        "tailorName" to tailorName,
        "orderId" to orderId,
        "garmentType" to garmentType,
        "lastMessage" to lastMessage,
        "lastMessageAt" to lastMessageAt,
        "lastSenderId" to lastSenderId,
        "participants" to participants,
        "unreadCounts" to unreadCounts,
        "createdAt" to createdAt
    )
}

data class ChatMessage(
    val messageId: String = "",
    val conversationId: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val tailorId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val senderRole: String = "",
    val receiverId: String = "",
    val text: String = "",
    val messageType: String = "TEXT",
    val imageBase64: String = "",
    val sentAt: Long = System.currentTimeMillis(),
    val deliveredAt: Long = 0L,
    val readAt: Long = 0L,
    val messageStatus: String = STATUS_SENT,
    val replyToMessageId: String = "",
    val replyPreviewText: String = "",
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "messageId" to messageId,
        "conversationId" to conversationId,
        "orderId" to orderId,
        "customerId" to customerId,
        "tailorId" to tailorId,
        "senderId" to senderId,
        "senderName" to senderName,
        "senderRole" to senderRole,
        "receiverId" to receiverId,
        "text" to text,
        "messageText" to text,
        "messageType" to messageType,
        "imageBase64" to imageBase64,
        "sentAt" to sentAt,
        "deliveredAt" to deliveredAt,
        "readAt" to readAt,
        "messageStatus" to messageStatus,
        "replyToMessageId" to replyToMessageId,
        "replyPreviewText" to replyPreviewText,
        "isRead" to isRead,
        "createdAt" to createdAt
    )

    companion object {
        const val STATUS_SENT = "SENT"
        const val STATUS_DELIVERED = "DELIVERED"
        const val STATUS_READ = "READ"
    }
}

data class TailorReview(
    val reviewId: String = "",
    val orderId: String = "",
    val tailorId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val garmentType: String = "",
    val rating: Float = 5.0f,
    val comment: String = "",
    val photoBase64: String = "",
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "reviewId" to reviewId,
        "orderId" to orderId,
        "tailorId" to tailorId,
        "customerId" to customerId,
        "customerName" to customerName,
        "garmentType" to garmentType,
        "rating" to rating,
        "comment" to comment,
        "photoBase64" to photoBase64,
        "createdAt" to createdAt
    )
}

data class ComplaintRecord(
    val complaintId: String = "",
    val reporterId: String = "",
    val reporterName: String = "",
    val orderId: String = "",
    val targetTailorId: String = "",
    val subject: String = "",
    val description: String = "",
    val status: String = "Open",
    val adminNotes: String = "",
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "complaintId" to complaintId,
        "reporterId" to reporterId,
        "reporterName" to reporterName,
        "orderId" to orderId,
        "targetTailorId" to targetTailorId,
        "subject" to subject,
        "description" to description,
        "status" to status,
        "adminNotes" to adminNotes,
        "createdAt" to createdAt
    )
}

data class FabricInventoryItem(
    val fabricId: String = "",
    val tailorId: String = "",
    val itemCategory: String = "Fabric",
    val fabricName: String = "",
    val fabricType: String = "",
    val color: String = "",
    val shade: String = "",
    val material: String = "",
    val pricePerMetre: Double = 0.0,
    val availableQuantity: Double = 0.0,
    val lowStockThreshold: Double = 3.0,
    val unit: String = "m",
    val supplier: String = "",
    val purchaseDate: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun isLowStock(): Boolean = availableQuantity <= lowStockThreshold

    fun toMap(): Map<String, Any> = mapOf(
        "fabricId" to fabricId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "itemCategory" to itemCategory,
        "fabricName" to fabricName,
        "fabricType" to fabricType,
        "color" to color,
        "shade" to shade,
        "material" to material,
        "pricePerMetre" to pricePerMetre,
        "availableQuantity" to availableQuantity,
        "lowStockThreshold" to lowStockThreshold,
        "unit" to unit,
        "supplier" to supplier,
        "purchaseDate" to purchaseDate,
        "updatedAt" to updatedAt
    )
}

data class WorkTask(
    val taskId: String = "",
    val tailorId: String = "",
    val orderId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val garmentType: String = "",
    val stage: String = "Stitching",
    val priority: String = "Medium",
    val dueDate: Long = System.currentTimeMillis() + 2L * 24 * 60 * 60 * 1000,
    val status: String = "Pending",
    val assignedStaffId: String = "",
    val assignedStaffName: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) : Serializable {
    fun isCompleted(): Boolean = status.equals("Completed", ignoreCase = true)

    fun toMap(): Map<String, Any> = mapOf(
        "taskId" to taskId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "orderId" to orderId,
        "customerId" to customerId,
        "customerName" to customerName,
        "garmentType" to garmentType,
        "stage" to stage,
        "priority" to priority,
        "dueDate" to dueDate,
        "status" to status,
        "assignedStaffId" to assignedStaffId,
        "assignedStaffName" to assignedStaffName,
        "notes" to notes,
        "createdAt" to createdAt,
        "updatedAt" to updatedAt
    )
}

data class StudioAppointment(
    val appointmentId: String = "",
    val tailorId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val orderId: String = "",
    val type: String = "Trial",
    val scheduledAt: Long = System.currentTimeMillis() + 24L * 60 * 60 * 1000,
    val status: String = "Scheduled",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "appointmentId" to appointmentId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "customerId" to customerId,
        "customerName" to customerName,
        "customerPhone" to customerPhone,
        "orderId" to orderId,
        "type" to type,
        "scheduledAt" to scheduledAt,
        "status" to status,
        "notes" to notes,
        "createdAt" to createdAt
    )
}

data class DesignReference(
    val designId: String = "",
    val tailorId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val category: String = "Blouse Design",
    val title: String = "",
    val notes: String = "",
    val imageBase64: String = "",
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "designId" to designId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "customerId" to customerId,
        "customerName" to customerName,
        "category" to category,
        "title" to title,
        "notes" to notes,
        "imageBase64" to imageBase64,
        "createdAt" to createdAt
    )
}

data class StaffMember(
    val staffId: String = "",
    val tailorId: String = "",
    val name: String = "",
    val role: String = "Master Cutter / Tailor",
    val phone: String = "",
    val active: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "staffId" to staffId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "name" to name,
        "role" to role,
        "phone" to phone,
        "active" to active,
        "createdAt" to createdAt
    )
}

data class StudioNotification(
    val notificationId: String = "",
    val tailorId: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "INFO",
    val referenceId: String = "",
    val orderId: String = "",
    val conversationId: String = "",
    val isRead: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) : Serializable {
    fun toMap(): Map<String, Any> = mapOf(
        "notificationId" to notificationId,
        "tailorId" to tailorId,
        "ownerId" to tailorId,
        "userId" to userId.ifBlank { tailorId },
        "title" to title,
        "message" to message,
        "type" to type,
        "referenceId" to referenceId,
        "orderId" to orderId,
        "conversationId" to conversationId,
        "isRead" to isRead,
        "createdAt" to createdAt
    )
}

data class DashboardStats(
    val totalCustomers: Int = 0,
    val totalOrders: Int = 0,
    val newOrders: Int = 0,
    val pendingOrders: Int = 0,
    val inProgressOrders: Int = 0,
    val readyOrders: Int = 0,
    val deliveredOrders: Int = 0,
    val cancelledOrders: Int = 0,
    val pendingPaymentsAmount: Double = 0.0,
    val totalRevenueAmount: Double = 0.0,
    val receivedAmount: Double = 0.0,
    val overdueOrdersCount: Int = 0,
    val lowStockCount: Int = 0,
    val unreadNotificationsCount: Int = 0,
    val recentOrders: List<TailoringOrder> = emptyList()
)
