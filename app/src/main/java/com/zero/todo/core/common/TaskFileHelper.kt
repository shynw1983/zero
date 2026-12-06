package com.zero.todo.core.common

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.zero.todo.data.local.entity.TaskFileEntity
import com.zero.todo.domain.model.TaskFileItem
import java.io.ByteArrayOutputStream
import java.io.File

internal data class PickedTaskFile(
    val fileName: String,
    val mimeType: String,
    val data: ByteArray,
    val sizeBytes: Int,
    val tooLarge: Boolean = false
)

internal object TaskFileHelper {
    fun readPickedFile(context: Context, uri: Uri): PickedTaskFile? {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(uri)?.trim()?.lowercase().orEmpty()
        val displayName = queryFileName(resolver, uri) ?: "attachment"

        if (rawMime.startsWith("image/")) {
            val bytes = readCompressedImage(resolver, uri) ?: return null
            if (bytes.size > TaskFileEntity.MAX_FILE_BYTES) {
                return PickedTaskFile(displayName, "image/jpeg", ByteArray(0), bytes.size, tooLarge = true)
            }
            return PickedTaskFile(
                fileName = if (displayName.contains('.')) displayName else "$displayName.jpg",
                mimeType = "image/jpeg",
                data = bytes,
                sizeBytes = bytes.size
            )
        }

        val mime = rawMime.ifBlank {
            when {
                displayName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
                displayName.endsWith(".md", ignoreCase = true) -> "text/markdown"
                displayName.endsWith(".csv", ignoreCase = true) -> "text/csv"
                displayName.endsWith(".txt", ignoreCase = true) -> "text/plain"
                else -> "application/octet-stream"
            }
        }
        val bytes = readLimitedBytes(resolver, uri, TaskFileEntity.MAX_FILE_BYTES)
            ?: return PickedTaskFile(displayName, mime, ByteArray(0), TaskFileEntity.MAX_FILE_BYTES + 1, tooLarge = true)
        if (bytes.isEmpty()) return null
        return PickedTaskFile(
            fileName = displayName,
            mimeType = mime,
            data = bytes,
            sizeBytes = bytes.size
        )
    }

    fun openFile(context: Context, file: TaskFileItem): Boolean {
        val bytes = file.data
        if (bytes.isEmpty()) return false
        val cacheDir = File(context.cacheDir, "task_files").apply { mkdirs() }
        val safeName = file.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file" }
        val target = File(cacheDir, "${file.id}_$safeName")
        target.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, file.mimeType.ifBlank { "application/octet-stream" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { false }
    }

    fun formatSize(sizeBytes: Int): String = when {
        sizeBytes >= 1024 * 1024 -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
        sizeBytes >= 1024 -> "${(sizeBytes / 1024).coerceAtLeast(1)} KB"
        else -> "$sizeBytes B"
    }

    private fun queryFileName(resolver: ContentResolver, uri: Uri): String? {
        if (uri.scheme == ContentResolver.SCHEME_FILE) return uri.lastPathSegment
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun readLimitedBytes(resolver: ContentResolver, uri: Uri, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        resolver.openInputStream(uri)?.use { input ->
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
        } ?: return null
        return out.toByteArray()
    }

    private fun readCompressedImage(resolver: ContentResolver, uri: Uri): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val probe = resolver.openInputStream(uri) ?: return null
        probe.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return try {
            for (quality in listOf(90, 75, 60, 45)) {
                val out = ByteArrayOutputStream()
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) && out.size() <= TaskFileEntity.MAX_FILE_BYTES) {
                    return out.toByteArray()
                }
            }
            null
        } finally {
            bitmap.recycle()
        }
    }
}
