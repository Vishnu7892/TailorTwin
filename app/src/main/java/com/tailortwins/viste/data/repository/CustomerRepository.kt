package com.tailortwins.viste.data.repository

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.tailortwins.viste.R
import com.tailortwins.viste.model.Customer
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.InputValidator
import kotlinx.coroutines.tasks.await

class CustomerRepository(private val context: Context) {

    suspend fun getCustomers(): Result<List<Customer>> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to view customers."))

        return try {
            val snapshot = try {
                db.collection(COLLECTION_CUSTOMERS)
                    .whereEqualTo("ownerId", uid)
                    .get()
                    .await()
            } catch (e: Exception) {
                throw e
            }
            val items = snapshot.documents
                .mapNotNull { doc -> parseCustomer(doc) }
                .filter { it.ownerId == uid || it.tailorId == uid }
                .sortedByDescending { it.createdAt }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCustomerById(customerId: String): Result<Customer> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))

        return try {
            val doc = db.collection(COLLECTION_CUSTOMERS).document(customerId).get().await()
            val customer = parseCustomer(doc)
                ?: return Result.failure(IllegalStateException("Customer record not found."))
            Result.success(customer)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveCustomer(customer: Customer): Result<Customer> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = FirebaseProvider.authOrNull(context)?.currentUser?.uid
            ?: return Result.failure(IllegalStateException("Please log in to save customer."))

        val normalizedPhone = InputValidator.normalizePhone(customer.phone)
        val trimmedEmail = customer.email.trim()

        return try {
            // Guard against duplicate phone or email for this studio owner
            val existing = getCustomers().getOrDefault(emptyList())
            val duplicate = existing.firstOrNull { item ->
                item.customerId != customer.customerId && (
                    (normalizedPhone.isNotEmpty() && InputValidator.normalizePhone(item.phone) == normalizedPhone) ||
                    (trimmedEmail.isNotEmpty() && item.email.equals(trimmedEmail, ignoreCase = true))
                )
            }
            if (duplicate != null) {
                return Result.failure(
                    IllegalArgumentException("A customer with this phone number or email already exists (${duplicate.fullName}).")
                )
            }

            val isEdit = customer.customerId.isNotBlank()
            val docRef = if (isEdit) {
                db.collection(COLLECTION_CUSTOMERS).document(customer.customerId)
            } else {
                db.collection(COLLECTION_CUSTOMERS).document()
            }

            val now = System.currentTimeMillis()
            val record = customer.copy(
                customerId = docRef.id,
                fullName = customer.fullName.trim(),
                phone = normalizedPhone.ifEmpty { customer.phone.trim() },
                email = trimmedEmail,
                address = customer.address.trim(),
                notes = customer.notes.trim(),
                ownerId = uid,
                tailorId = uid,
                createdAt = if (isEdit && customer.createdAt > 0L) customer.createdAt else now,
                updatedAt = now
            )

            docRef.set(record.toMap()).await()
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteCustomer(customerId: String): Result<Unit> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            db.collection(COLLECTION_CUSTOMERS).document(customerId).delete().await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseCustomer(doc: DocumentSnapshot): Customer? {
        if (!doc.exists()) return null
        return Customer(
            customerId = doc.getString("customerId")?.takeIf { it.isNotBlank() } ?: doc.id,
            fullName = doc.getString("fullName") ?: doc.getString("name") ?: "Unnamed Customer",
            phone = doc.getString("phone") ?: "",
            email = doc.getString("email") ?: "",
            address = doc.getString("address") ?: "",
            notes = doc.getString("notes") ?: "",
            photoBase64 = doc.getString("photoBase64") ?: "",
            ownerId = doc.getString("ownerId") ?: "",
            tailorId = doc.getString("tailorId") ?: (doc.getString("ownerId") ?: ""),
            createdAt = FormatUtils.parseTimestamp(doc.get("createdAt")),
            updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
        )
    }

    companion object {
        const val COLLECTION_CUSTOMERS = "customers"
    }
}
