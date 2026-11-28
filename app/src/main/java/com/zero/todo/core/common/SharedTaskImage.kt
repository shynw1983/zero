package com.zero.todo.core.common

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.zero.todo.data.local.entity.TaskAttachmentEntity
import java.io.ByteArrayOutputStream

internal fun readSharedTaskImage(resolver: ContentResolver, uri: Uri): ByteArray? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri) ?: return null
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        ?: return null
    try {
        for (quality in listOf(90, 75, 60, 45)) {
            val output = ByteArrayOutputStream()
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output) &&
                output.size() <= TaskAttachmentEntity.MAX_BYTES
            ) {
                return output.toByteArray()
            }
        }
        return null
    } finally {
        bitmap.recycle()
    }
}
