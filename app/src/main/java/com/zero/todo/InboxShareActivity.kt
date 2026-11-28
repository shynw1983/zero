package com.zero.todo

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.zero.todo.core.common.ZeroShareIntentParser

class InboxShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val share = ZeroShareIntentParser.extract(intent)
        if (share != null) {
            val forwarded = Intent(intent).setClass(this, MainActivity::class.java)
                .putExtra(ZeroShareIntentParser.EXTRA_INBOX_CAPTURE_ID, share.id)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val uri = share.imageUri?.let(Uri::parse)
            if (uri?.scheme == "content") {
                forwarded.clipData = forwarded.clipData ?: ClipData.newRawUri(null, uri)
                forwarded.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(forwarded)
        }
        finish()
    }
}
