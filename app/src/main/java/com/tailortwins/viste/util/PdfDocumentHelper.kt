package com.tailortwins.viste.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class SavedPdfResult(
    val internalFile: File,
    val publicDisplayPath: String
)

object PdfDocumentHelper {

    suspend fun savePdfToDownloads(
        context: Context,
        sourceFile: File,
        displayFileName: String
    ): SavedPdfResult = withContext(Dispatchers.IO) {
        val safeName = if (displayFileName.endsWith(".pdf", ignoreCase = true)) {
            displayFileName
        } else {
            "$displayFileName.pdf"
        }

        val publicPath = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TailorTwin")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Downloads/TailorTwin/$safeName"
                } else {
                    sourceFile.absolutePath
                }
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "TailorTwin"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, safeName)
                sourceFile.inputStream().use { input ->
                    FileOutputStream(dest).use { out -> input.copyTo(out) }
                }
                dest.absolutePath
            }
        }.getOrElse {
            sourceFile.absolutePath
        }

        SavedPdfResult(internalFile = sourceFile, publicDisplayPath = publicPath)
    }

    suspend fun saveBitmapToDownloads(
        context: Context,
        bitmap: android.graphics.Bitmap,
        fileName: String
    ): String = withContext(Dispatchers.IO) {
        val safeName = if (fileName.endsWith(".jpg", true) || fileName.endsWith(".png", true)) {
            fileName
        } else {
            "$fileName.jpg"
        }
        val cacheDir = File(context.cacheDir, "captures").apply { mkdirs() }
        val internal = File(cacheDir, safeName)
        FileOutputStream(internal).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "image/jpeg")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TailorTwin")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        internal.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Downloads/TailorTwin/$safeName"
                } else {
                    internal.absolutePath
                }
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "TailorTwin"
                ).apply { mkdirs() }
                val dest = File(downloadsDir, safeName)
                internal.inputStream().use { input -> FileOutputStream(dest).use { out -> input.copyTo(out) } }
                dest.absolutePath
            }
        }.getOrElse { internal.absolutePath }
    }
}
