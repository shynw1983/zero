package com.zero.todo.data.cloud

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.zero.todo.BuildConfig
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

internal object CloudTransport {
    val configured get() = BuildConfig.SUPABASE_URL.isNotEmpty()
    fun post(path: String, body: JSONObject, bearer: String? = null): Any {
        check(configured) { "cloud_unconfigured" }
        val connection = URL(BuildConfig.SUPABASE_URL + path).openConnection() as HttpsURLConnection
        return try {
            connection.connectTimeout = 15000
            connection.readTimeout = 25000
            connection.instanceFollowRedirects = false
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            bearer?.let { connection.setRequestProperty("Authorization", "Bearer $it") }
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = connection.responseCode
            if (status !in 200..299) {
                val reason = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val jsonError = runCatching { JSONObject(reason) }.getOrNull()
                val code = jsonError?.optString("message").orEmpty()
                val pgCode = jsonError?.optString("code").orEmpty()
                error(when {
                    code == "zero_nickname_invalid" -> "cloud_nickname_invalid"
                    code == "zero_nickname_taken" -> "cloud_nickname_taken"
                    code == "zero_conflict" -> "cloud_conflict"
                    code == "zero_scope" -> "cloud_scope_error"
                    code == "zero_access" -> "cloud_access"
                    code == "zero_profile_required" -> "cloud_auth_error"
                    code == "zero_invitation" -> "cloud_invite_invalid"
                    code == "zero_recipient" -> "cloud_recipient_error"
                    code == "zero_rate_limit" || status == 429 -> "cloud_rate_limit"
                    pgCode == "PGRST202" -> "cloud_upgrade_required"
                    path.startsWith("/auth/") -> "cloud_auth_error"
                    else -> "cloud_service_error"
                })
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            if (text.isBlank()) JSONObject.NULL else JSONTokener(text).nextValue()
        } finally { connection.disconnect() }
    }
}

internal object SessionCipher {
    private const val ALIAS = "zero-account-session-v1"
    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }
    fun decrypt(value: String): String {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        }
        return cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }
}
