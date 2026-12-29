package com.tailortwins.viste.data.repository

import android.content.Context
import com.tailortwins.viste.R
import com.tailortwins.viste.model.UserProfile
import com.tailortwins.viste.util.FirebaseProvider
import com.tailortwins.viste.util.FormatUtils
import com.tailortwins.viste.util.SessionManager
import kotlinx.coroutines.tasks.await

class AuthRepository(private val context: Context) {

    private val sessionManager = SessionManager.getInstance(context)

    fun isFirebaseReady(): Boolean = FirebaseProvider.isConfigured(context)

    fun isLoggedIn(): Boolean {
        val auth = FirebaseProvider.authOrNull(context) ?: return false
        return auth.currentUser != null
    }

    fun getCurrentUid(): String? = FirebaseProvider.authOrNull(context)?.currentUser?.uid

    fun getCachedProfile(): UserProfile? = sessionManager.getUserProfile()

    suspend fun login(email: String, password: String): Result<UserProfile> {
        val auth = FirebaseProvider.authOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))

        return try {
            val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
            val firebaseUser = result.user
                ?: return Result.failure(IllegalStateException("Authentication failed."))

            val doc = db.collection(COLLECTION_USERS).document(firebaseUser.uid).get().await()
            @Suppress("UNCHECKED_CAST")
            val profile = if (doc.exists()) {
                UserProfile(
                    uid = firebaseUser.uid,
                    fullName = doc.getString("fullName") ?: (firebaseUser.displayName ?: email.substringBefore("@")),
                    email = doc.getString("email") ?: (firebaseUser.email ?: email),
                    phone = doc.getString("phone") ?: "",
                    role = doc.getString("role") ?: UserProfile.ROLE_TAILOR,
                    studioName = doc.getString("studioName") ?: "",
                    photoBase64 = doc.getString("photoBase64") ?: "",
                    savedAddresses = (doc.get("savedAddresses") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                    createdAt = FormatUtils.parseTimestamp(doc.get("createdAt")),
                    updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
                )
            } else {
                val created = UserProfile(
                    uid = firebaseUser.uid,
                    fullName = firebaseUser.displayName ?: email.substringBefore("@"),
                    email = firebaseUser.email ?: email.trim(),
                    phone = "",
                    role = UserProfile.ROLE_TAILOR
                )
                db.collection(COLLECTION_USERS).document(firebaseUser.uid).set(created.toMap()).await()
                created
            }
            sessionManager.saveUserProfile(profile)
            com.tailortwins.viste.util.TailorTwinMessagingService.syncFcmToken(context)
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun register(
        fullName: String,
        email: String,
        phone: String,
        password: String,
        role: String
    ): Result<UserProfile> {
        val auth = FirebaseProvider.authOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))

        return try {
            val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
            val firebaseUser = result.user
                ?: return Result.failure(IllegalStateException("Failed to create account."))

            val now = System.currentTimeMillis()
            val profile = UserProfile(
                uid = firebaseUser.uid,
                fullName = fullName.trim(),
                email = email.trim(),
                phone = phone.trim(),
                role = role.lowercase().trim(),
                createdAt = now,
                updatedAt = now
            )
            db.collection(COLLECTION_USERS).document(firebaseUser.uid).set(profile.toMap()).await()
            if (profile.isTailor()) {
                val studioInit = mapOf(
                    "tailorId" to firebaseUser.uid,
                    "tailorName" to profile.fullName,
                    "studioName" to profile.studioName.ifBlank { "${profile.fullName} Studio" },
                    "phone" to profile.phone,
                    "email" to profile.email,
                    "availableForOrders" to true,
                    "updatedAt" to now
                )
                runCatching { db.collection("tailors").document(firebaseUser.uid).set(studioInit).await() }
            } else if (profile.isCustomer()) {
                val custInit = mapOf(
                    "customerId" to firebaseUser.uid,
                    "customerUid" to firebaseUser.uid,
                    "fullName" to profile.fullName,
                    "phone" to profile.phone,
                    "email" to profile.email,
                    "ownerId" to firebaseUser.uid,
                    "createdAt" to now,
                    "updatedAt" to now
                )
                runCatching { db.collection("customers").document(firebaseUser.uid).set(custInit).await() }
            }
            sessionManager.saveUserProfile(profile)
            com.tailortwins.viste.util.TailorTwinMessagingService.syncFcmToken(context)
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendPasswordReset(email: String): Result<Unit> {
        val auth = FirebaseProvider.authOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        return try {
            auth.sendPasswordResetEmail(email.trim()).await()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun refreshCurrentProfile(): Result<UserProfile> {
        val auth = FirebaseProvider.authOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val firebaseUser = auth.currentUser
            ?: return Result.failure(IllegalStateException("User not signed in."))

        return try {
            val doc = db.collection(COLLECTION_USERS).document(firebaseUser.uid).get().await()
            @Suppress("UNCHECKED_CAST")
            val profile = if (doc.exists()) {
                UserProfile(
                    uid = firebaseUser.uid,
                    fullName = doc.getString("fullName") ?: "",
                    email = doc.getString("email") ?: (firebaseUser.email ?: ""),
                    phone = doc.getString("phone") ?: "",
                    role = doc.getString("role") ?: UserProfile.ROLE_TAILOR,
                    studioName = doc.getString("studioName") ?: "",
                    photoBase64 = doc.getString("photoBase64") ?: "",
                    savedAddresses = (doc.get("savedAddresses") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                    createdAt = FormatUtils.parseTimestamp(doc.get("createdAt")),
                    updatedAt = FormatUtils.parseTimestamp(doc.get("updatedAt"))
                )
            } else {
                UserProfile(
                    uid = firebaseUser.uid,
                    fullName = firebaseUser.displayName ?: "TailorTwin User",
                    email = firebaseUser.email ?: ""
                )
            }
            sessionManager.saveUserProfile(profile)
            Result.success(profile)
        } catch (e: Exception) {
            getCachedProfile()?.let { Result.success(it) } ?: Result.failure(e)
        }
    }

    suspend fun updateCurrentUserProfile(
        fullName: String,
        phone: String,
        photoBase64: String,
        savedAddresses: List<String>
    ): Result<UserProfile> {
        val db = FirebaseProvider.firestoreOrNull(context)
            ?: return Result.failure(IllegalStateException(context.getString(R.string.error_firebase_not_configured)))
        val uid = getCurrentUid() ?: return Result.failure(IllegalStateException("Not signed in."))
        return try {
            val current = getCachedProfile() ?: UserProfile(uid = uid)
            val updated = current.copy(
                fullName = fullName.trim(),
                phone = phone.trim(),
                photoBase64 = photoBase64,
                savedAddresses = savedAddresses,
                updatedAt = System.currentTimeMillis()
            )
            db.collection(COLLECTION_USERS).document(uid).set(updated.toMap()).await()
            sessionManager.saveUserProfile(updated)
            Result.success(updated)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun logout() {
        FirebaseProvider.authOrNull(context)?.signOut()
        sessionManager.clearSession()
    }

    companion object {
        const val COLLECTION_USERS = "users"
    }
}
