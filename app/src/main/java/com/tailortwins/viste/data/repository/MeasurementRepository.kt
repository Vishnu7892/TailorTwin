package com.tailortwins.viste.data.repository

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.tailortwins.viste.R
import com.tailortwins.viste.model.BodyMeasurement
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.SessionManager
import kotlinx.coroutines.tasks.await

class MeasurementRepository(private val context: Context) {

    suspend fun getMeasurements(customerId: String? = null): Result<List<BodyMeasurement>> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to view measurements."))

        return try {
            val snapshot = if (!customerId.isNullOrBlank()) {
                db.collection(COLLECTION_MEASUREMENTS)
                    .whereEqualTo("customerId", customerId)
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
            } else {
                db.collection(COLLECTION_MEASUREMENTS)
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
            }
            val items = snapshot.documents
                .mapNotNull { parseMeasurement(it) }
                .filter { it.ownerId == uid || it.tailorId == uid || it.customerId == uid }
                .sortedByDescending { it.updatedAt }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getMeasurementsForCurrentUser(): Result<List<BodyMeasurement>> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to view measurements."))

        return try {
            val byCustomerId = db.collection(COLLECTION_MEASUREMENTS)
                .whereEqualTo("customerId", uid)
                .get()
                .await()
            val byOwnerId = db.collection(COLLECTION_MEASUREMENTS)
                .whereEqualTo("ownerId", uid)
                .get()
                .await()

            val merged = LinkedHashMap<String, BodyMeasurement>()
            (byCustomerId.documents + byOwnerId.documents)
                .mapNotNull { parseMeasurement(it) }
                .forEach { merged[it.measurementId] = it }

            val profile = SessionManager.getInstance(context).getUserProfile()
            if (profile == null || !profile.isCustomer()) {
                val allResult = getMeasurements(null).getOrDefault(emptyList())
                allResult.forEach { merged.putIfAbsent(it.measurementId, it) }
            }

            Result.success(merged.values.sortedByDescending { it.updatedAt })
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getMeasurementById(measurementId: String): Result<BodyMeasurement> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            val doc = db.collection(COLLECTION_MEASUREMENTS).document(measurementId).get().await()
            val item = parseMeasurement(doc)
                ?: return Result.failure(IllegalStateException("Measurement not found."))
            Result.success(item)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveMeasurement(measurement: BodyMeasurement): Result<BodyMeasurement> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to save measurements."))

        return try {
            val isEdit = measurement.measurementId.isNotBlank()
            val docRef = if (isEdit) {
                db.collection(COLLECTION_MEASUREMENTS).document(measurement.measurementId)
            } else {
                db.collection(COLLECTION_MEASUREMENTS).document()
            }

            val now = System.currentTimeMillis()
            val profile = SessionManager.getInstance(context).getUserProfile()
            val isCustomer = profile?.isCustomer() == true
            val resolvedCustomerId = if (measurement.customerId.isNotBlank()) measurement.customerId else if (isCustomer) uid else uid
            val resolvedTailorId = if (isCustomer) measurement.tailorId else measurement.tailorId.ifBlank { uid }
            val record = measurement.copy(
                measurementId = docRef.id,
                customerId = resolvedCustomerId,
                ownerId = uid,
                tailorId = resolvedTailorId,
                createdAt = if (isEdit && measurement.createdAt > 0L) measurement.createdAt else now,
                updatedAt = now
            )

            docRef.set(record.toMap()).await()
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteMeasurement(measurementId: String): Result<Unit> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            db.collection(COLLECTION_MEASUREMENTS).document(measurementId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseMeasurement(doc: DocumentSnapshot): BodyMeasurement? {
        if (!doc.exists()) return null

        val rawFields = doc.get("fields") as? Map<String, Any?>
            ?: doc.get("measurements_cm") as? Map<String, Any?>
            ?: emptyMap()
        val parsedFields = rawFields.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawCustom = doc.get("customFields") as? Map<String, Any?> ?: emptyMap()
        val parsedCustom = rawCustom.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawAi = doc.get("aiEstimatedFields") as? Map<String, Any?> ?: emptyMap()
        val parsedAi = rawAi.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawConf = doc.get("confidenceValues") as? Map<String, Any?> ?: emptyMap()
        val parsedConf = rawConf.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawErr = doc.get("errorRanges") as? Map<String, Any?> ?: emptyMap()
        val parsedErr = rawErr.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        val rawCorr = doc.get("correctedMeasurements") as? Map<String, Any?> ?: emptyMap()
        val parsedCorr = rawCorr.mapNotNull { (k, v) ->
            (v as? Number)?.toDouble()?.let { k to it }
        }.toMap()

        return BodyMeasurement(
            measurementId = doc.getString("measurementId")?.takeIf { it.isNotBlank() } ?: doc.id,
            profileName = doc.getString("profileName") ?: "",
            customerId = doc.getString("customerId") ?: doc.getString("customerUid") ?: doc.getString("customer_id") ?: "",
            customerName = doc.getString("customerName") ?: "",
            garmentType = doc.getString("garmentType") ?: "Blouse",
            unit = doc.getString("unit") ?: BodyMeasurement.UNIT_CM,
            heightCm = (doc.get("heightCm") as? Number)?.toDouble() ?: (parsedFields["height"] ?: 0.0),
            fields = parsedFields,
            aiEstimatedFields = parsedAi,
            confidenceValues = parsedConf,
            errorRanges = parsedErr,
            correctedMeasurements = parsedCorr,
            customFields = parsedCustom,
            captureMode = doc.getString("captureMode") ?: "Manual",
            measurementSource = doc.getString("measurementSource") ?: (doc.getString("captureMode") ?: "Manual"),
            modelVersion = doc.getString("modelVersion") ?: "",
            aiConfidence = (doc.get("aiConfidence") as? Number)?.toDouble() ?: 0.0,
            calibrationNote = doc.getString("calibrationNote") ?: "",
            frontPhotoBase64 = doc.getString("frontPhotoBase64") ?: "",
            sidePhotoBase64 = doc.getString("sidePhotoBase64") ?: "",
            frontPhotoUrl = doc.getString("frontPhotoUrl") ?: "",
            sidePhotoUrl = doc.getString("sidePhotoUrl") ?: "",
            assignedOrderId = doc.getString("assignedOrderId") ?: "",
            customerConfirmed = doc.getBoolean("customerConfirmed") ?: false,
            tailorVerificationStatus = doc.getString("tailorVerificationStatus") ?: "Pending Review",
            tailorFeedback = doc.getString("tailorFeedback") ?: "",
            notes = doc.getString("notes") ?: "",
            ownerId = doc.getString("ownerId") ?: "",
            tailorId = doc.getString("tailorId") ?: "",
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt") ?: doc.get("created_at")),
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt") ?: doc.get("createdAt"))
        )
    }

    companion object {
        const val COLLECTION_MEASUREMENTS = "measurements"
    }
}
