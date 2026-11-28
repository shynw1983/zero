package com.zero.todo.core.common

import android.content.Intent
import android.net.Uri
import android.os.Build

data class SharedCapturePayload(
    val id: Long = System.nanoTime(),
    val text: String = "",
    val imageUri: String? = null,
    val saveOffline: Boolean = false
)

/**
 * Extracts text notes and shared image URIs from Android `ACTION_SEND` share intents
 * so users can forward chats, bills, or screenshots from WeChat/LINE/Gallery straight into ZERO AI.
 */
object ZeroShareIntentParser {
    const val EXTRA_INBOX_CAPTURE_ID = "com.zero.todo.INBOX_CAPTURE_ID"

    fun extract(intent: Intent?): SharedCapturePayload? {
        if (intent == null || intent.action != Intent.ACTION_SEND) return null

        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val captureId = intent.getLongExtra(EXTRA_INBOX_CAPTURE_ID, 0L)
        val extraText = if (captureId != 0L) rawText else rawText.trim()
        val combinedText = when {
            subject.isNotEmpty() && extraText.isNotEmpty() -> {
                if (extraText.startsWith(subject) || extraText.contains(subject)) extraText
                else "$subject\n$extraText"
            }
            extraText.isNotEmpty() -> extraText
            subject.isNotEmpty() -> subject
            else -> ""
        }

        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

        if (combinedText.isEmpty() && streamUri == null) return null
        return SharedCapturePayload(
            id = captureId.takeUnless { it == 0L } ?: System.nanoTime(),
            text = combinedText,
            imageUri = streamUri?.toString(),
            saveOffline = captureId != 0L
        )
    }
}
