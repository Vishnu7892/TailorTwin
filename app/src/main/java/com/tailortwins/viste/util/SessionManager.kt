package com.tailortwins.viste.util

import android.content.Context
import android.content.SharedPreferences
import com.tailortwins.viste.BuildConfig
import com.tailortwins.viste.model.UserProfile

class SessionManager private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun saveUserProfile(profile: UserProfile) {
        prefs.edit()
            .putString(KEY_UID, profile.uid)
            .putString(KEY_NAME, profile.fullName)
            .putString(KEY_EMAIL, profile.email)
            .putString(KEY_PHONE, profile.phone)
            .putString(KEY_ROLE, profile.role)
            .apply()
    }

    fun getUserProfile(): UserProfile? {
        val uid = prefs.getString(KEY_UID, null) ?: return null
        return UserProfile(
            uid = uid,
            fullName = prefs.getString(KEY_NAME, "") ?: "",
            email = prefs.getString(KEY_EMAIL, "") ?: "",
            phone = prefs.getString(KEY_PHONE, "") ?: "",
            role = prefs.getString(KEY_ROLE, UserProfile.ROLE_TAILOR) ?: UserProfile.ROLE_TAILOR
        )
    }

    fun clearSession() {
        val savedBaseUrl = getBackendBaseUrl()
        prefs.edit().clear()
            .putString(KEY_BACKEND_URL, savedBaseUrl)
            .apply()
    }

    fun getBackendBaseUrl(): String {
        val raw = prefs.getString(KEY_BACKEND_URL, BuildConfig.FASTAPI_BASE_URL)
            ?: BuildConfig.FASTAPI_BASE_URL
        return if (raw.endsWith("/")) raw else "$raw/"
    }

    fun setBackendBaseUrl(url: String) {
        val trimmed = url.trim().ifEmpty { BuildConfig.FASTAPI_BASE_URL }
        val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        prefs.edit().putString(KEY_BACKEND_URL, normalized).apply()
    }

    companion object {
        private const val PREF_NAME = "tailortwin_viste_prefs"
        private const val KEY_UID = "uid"
        private const val KEY_NAME = "full_name"
        private const val KEY_EMAIL = "email"
        private const val KEY_PHONE = "phone"
        private const val KEY_ROLE = "role"
        private const val KEY_BACKEND_URL = "backend_base_url"

        @Volatile
        private var instance: SessionManager? = null

        fun getInstance(context: Context): SessionManager {
            return instance ?: synchronized(this) {
                instance ?: SessionManager(context).also { instance = it }
            }
        }
    }
}
