package com.zero.todo.core.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TaskFileHelperTest {
    @Test
    fun pickerReadsPngAndJpegAndRejectsMalformedImage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = File(context.cacheDir, "task_files").apply { mkdirs() }
        val authority = "${context.packageName}.fileprovider"
        shadowOf(MimeTypeMap.getSingleton()).apply {
            addExtensionMimeTypeMapping("png", "image/png")
            addExtensionMimeTypeMapping("jpg", "image/jpeg")
        }
        val bitmap = Bitmap.createBitmap(2400, 800, Bitmap.Config.ARGB_8888)
        try {
            for ((suffix, format) in listOf("png" to Bitmap.CompressFormat.PNG, "jpg" to Bitmap.CompressFormat.JPEG)) {
                val file = File(dir, "picker.$suffix")
                file.outputStream().use { assertTrue(bitmap.compress(format, 90, it)) }
                val uri = FileProvider.getUriForFile(context, authority, file)
                val picked = requireNotNull(TaskFileHelper.readPickedFile(context, uri))
                assertEquals("image/jpeg", picked.mimeType)
                assertEquals(picked.data.size, picked.sizeBytes)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(picked.data, 0, picked.data.size, bounds)
                assertEquals(1200, bounds.outWidth)
                assertEquals(400, bounds.outHeight)
                assertEquals("image/jpeg", bounds.outMimeType)
                file.writeBytes(byteArrayOf(1, 2, 3))
                assertNull(TaskFileHelper.readPickedFile(context, uri))
            }
        } finally {
            bitmap.recycle()
        }
    }
}
