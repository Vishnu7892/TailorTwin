package com.tailortwins.viste.util

import android.content.Context
import android.net.Uri
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.tasks.await
import java.io.File

object FirebaseStorageHelper {

    suspend fun uploadImageUri(
        context: Context,
        uri: Uri,
        remotePath: String
    ): String? = runCatching {
        if (!FirebaseProvider.isConfigured(context)) return null
        val ref = FirebaseStorage.getInstance().reference.child(remotePath)
        ref.putFile(uri).await()
        ref.downloadUrl.await().toString()
    }.getOrNull()

    suspend fun uploadFile(
        context: Context,
        file: File,
        remotePath: String
    ): String? = runCatching {
        if (!FirebaseProvider.isConfigured(context) || !file.exists()) return null
        val ref = FirebaseStorage.getInstance().reference.child(remotePath)
        ref.putFile(Uri.fromFile(file)).await()
        ref.downloadUrl.await().toString()
    }.getOrNull()
}
