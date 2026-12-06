package com.zero.todo.data.backup

import androidx.room.withTransaction
import com.zero.todo.BuildConfig
import com.zero.todo.data.cloud.CloudState
import com.zero.todo.data.cloud.SessionCipher
import com.zero.todo.data.local.ZeroDatabase
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONObject

internal class WebDavWorkspace(
    private val db: ZeroDatabase,
    private val seal: (String) -> String = SessionCipher::encrypt,
    private val open: (String) -> String = SessionCipher::decrypt
) {
    private val dao = db.cloudState()
    private val localOnly = BuildConfig.SUPABASE_URL.isEmpty()
    val configs = dao.observeWebDav(localOnly).distinctUntilChanged().map { row ->
        if (row == null) WebDavConfig() else decode(row.name, row.value)
    }

    suspend fun isActive(scope: String) = dao.webDavScope(localOnly) == scope

    suspend fun activeConfig(scope: String): WebDavConfig? = db.withTransaction {
        if (!isActive(scope)) return@withTransaction null
        decode(scope, dao.get("webdav:$scope").orEmpty())
    }

    suspend fun save(config: WebDavConfig) = db.withTransaction {
        val scope = config.ownerScope ?: return@withTransaction
        if (!isActive(scope)) return@withTransaction
        val json = JSONObject().put("url", config.serverUrl).put("user", config.username)
            .put("password", config.password).put("file", config.remoteFileName)
            .put("hours", config.autoBackupIntervalHours).put("last", config.lastAutoBackupAt)
        dao.put(CloudState("webdav:$scope", seal(json.toString())))
    }

    suspend fun recordSuccess(config: WebDavConfig) = db.withTransaction {
        val scope = config.ownerScope ?: return@withTransaction
        val current = activeConfig(scope) ?: return@withTransaction
        if (current.copy(lastAutoBackupAt = config.lastAutoBackupAt) == config)
            save(current.copy(lastAutoBackupAt = System.currentTimeMillis()))
    }

    private fun decode(scope: String, encoded: String): WebDavConfig {
        if (encoded.isEmpty()) return WebDavConfig(ownerScope = scope)
        // A restored database may no longer have its original device Keystore key.
        val json = runCatching { JSONObject(open(encoded)) }.getOrNull() ?: return WebDavConfig(ownerScope = scope)
        return WebDavConfig(json.optString("url"), json.optString("user"), json.optString("password"),
            json.optString("file", WebDavConfig().remoteFileName), json.optInt("hours"), json.optLong("last").takeIf { it > 0 }, scope)
    }
}
