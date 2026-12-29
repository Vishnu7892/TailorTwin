package com.tailortwins.viste.util

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object FirebaseProvider {

    fun isConfigured(context: Context): Boolean {
        return try {
            FirebaseApp.getApps(context.applicationContext).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    fun authOrNull(context: Context): FirebaseAuth? {
        return if (isConfigured(context)) FirebaseAuth.getInstance() else null
    }

    fun firestoreOrNull(context: Context): FirebaseFirestore? {
        return if (isConfigured(context)) FirebaseFirestore.getInstance() else null
    }
}
