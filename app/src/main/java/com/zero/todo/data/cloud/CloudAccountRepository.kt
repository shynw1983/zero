package com.zero.todo.data.cloud

import android.content.Context
import android.util.AtomicFile
import androidx.room.withTransaction
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.local.ZeroDatabase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CloudAccountRepository internal constructor(
    private val db: ZeroDatabase,
    private val backup: ZeroBackupManager,
    private val context: Context,
    private val request: (String, JSONObject, String?) -> Any,
    private val seal: (String) -> String,
    private val open: (String) -> String,
    private val clearAccountAlarms: (List<String>) -> Unit = {}
) {
    @Inject constructor(db: ZeroDatabase, backup: ZeroBackupManager, @ApplicationContext context: Context,
                        reminders: com.zero.todo.core.notification.ReminderScheduler) :
        this(db, backup, context, CloudTransport::post, SessionCipher::encrypt, SessionCipher::decrypt, { ids ->
            ids.forEach(reminders::cancelTaskReminder)
            androidx.core.app.NotificationManagerCompat.from(context).cancelAll()
        })
    private val lock = Mutex()
    private val dao get() = db.cloudState()
    private val _workspaceChanges = MutableStateFlow(0L)
    val workspaceChanges = _workspaceChanges.asStateFlow()
    private val _email = MutableStateFlow<String?>(null)
    val email = _email.asStateFlow()
    private suspend fun <T> serialized(block: suspend () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    // Alternating slots let the Room transaction commit the file pointer with the workspace.
    private suspend fun writeFile(name: String, data: JSONObject) {
        val slot = if (dao.get(name) == "a") "b" else "a"
        val file = AtomicFile(File(context.noBackupFilesDir, "cloud-$name-$slot.json"))
        val out = file.startWrite()
        try {
            out.write(data.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) { file.failWrite(out); throw e }
        dao.put(CloudState(name, slot))
    }
    private suspend fun readFile(name: String): JSONObject? = dao.get(name)?.let { slot ->
        JSONObject(AtomicFile(File(context.noBackupFilesDir,"cloud-$name-$slot.json")).readFully().toString(Charsets.UTF_8))
    }
    private suspend fun workspace() = JSONObject(backup.exportJson()).apply { remove("exportedAt") }
    suspend fun load() = serialized { _email.value = dao.get("email") }
    suspend fun send(email: String) = serialized {
        request("/auth/v1/otp", JSONObject().put("email", email.trim()).put("create_user", false), null)
        Unit
    }

    private fun prepare(session: JSONObject): JSONObject {
        val user = session.getJSONObject("user")
        return JSONObject().put("id", UUID.fromString(user.getString("id")).toString()).put("email",user.getString("email"))
            .put("access",session.getString("access_token")).put("refresh",session.getString("refresh_token"))
            .put("expires", System.currentTimeMillis() + session.getLong("expires_in") * 1000)
    }

    suspend fun verify(email: String, code: String) = serialized {
        val auth = prepare(request("/auth/v1/verify", JSONObject().put("email",email.trim())
            .put("token",code.trim()).put("type","email"), null) as JSONObject)
        // Check the beta roster before switching or sending any device data.
        request("/rest/v1/rpc/zero_sync", JSONObject(), auth.getString("access"))
        db.withTransaction {
            val id = auth.getString("id")
            val oldId = dao.get("account")
            if (oldId != id) {
                val departing = workspace()
                writeFile("park-"+(oldId ?: "guest"), departing)
                clearAccountAlarms(departing.getJSONArray("tasks").objects().map { it.getString("id") })
                backup.importJson((readFile("park-$id") ?: emptyWorkspace()).toString())
            }
            dao.put(CloudState("account",id))
            dao.put(CloudState("email",auth.getString("email")))
            dao.put(CloudState("session",seal(auth.toString())))
        }
        _email.value = auth.getString("email")
        _workspaceChanges.value++
    }

    private suspend fun auth(): JSONObject {
        val session = JSONObject(open(checkNotNull(dao.get("session")) { "cloud_auth_error" }))
        if (session.getLong("expires") > System.currentTimeMillis()+60000) return session
        val fresh = prepare(request("/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token",session.getString("refresh")), null) as JSONObject)
        check(fresh.getString("id")==dao.get("account")) { "cloud_auth_error" }
        dao.put(CloudState("session", seal(fresh.toString())))
        return fresh
    }
    private suspend fun rpc(name: String, args: JSONObject): Any =
        request("/rest/v1/rpc/zero_$name",args,auth().getString("access"))

    suspend fun sync(reset: Boolean = false) = serialized { syncLocked(reset) }
    private suspend fun syncLocked(reset: Boolean = false) {
        val id = dao.get("account") ?: return
        val baseline = readFile("base-$id")
        val local = workspace()
        val result = rpc("sync", JSONObject()
            .put("changes", if (reset) JSONArray() else changesSince(local,baseline))
            .put("known", if (reset) JSONObject() else baseline?.getJSONObject("versions") ?: JSONObject())) as JSONObject
        val rows = result.optJSONArray("rows") ?: return
        db.withTransaction {
            // UI and widget edits made while the request was in flight must survive.
            check(changesSince(workspace(),JSONObject().put("rows",JSONArray()).put("local",local)).length()==0) { "cloud_retry" }
            backup.importJson(materialize(rows).toString(),saveRestorePoint=reset)
            writeFile("base-$id", result.put("local",workspace()))
        }
        _workspaceChanges.value++
    }
    suspend fun copyGuest() = serialized {
        check(dao.get("account") != null)
        val guest = readFile("park-guest") ?: return@serialized
        db.withTransaction {
            val local = workspace()
            val present = changesSince(local,null).objects().map { it.getString("kind") to it.getString("id") }.toSet()
            for (row in changesSince(guest,null).objects()) {
                if ((row.getString("kind") to row.getString("id")) !in present)
                    local.getJSONArray(row.getString("kind")).put(row.getJSONObject("after"))
            }
            backup.importJson(local.toString())
        }
        syncLocked()
    }
    suspend fun invite(task: String, recipient: String): String = serialized {
        syncLocked()
        val token = rpc("invite",JSONObject().put("task_id",task).put("recipient",recipient.trim())) as String
        syncLocked()
        "https://zero2do.vercel.app/#invite=$token"
    }
    suspend fun join(link: String) = serialized {
        val token = link.trim().substringAfterLast("#invite=")
        require(runCatching { UUID.fromString(token).toString().equals(token,true) }.getOrDefault(false)) { "cloud_invite_invalid" }
        rpc("join",JSONObject().put("invitation",token))
        syncLocked()
    }
    suspend fun logout() = serialized {
        val id = dao.get("account") ?: return@serialized
        runCatching {
            request("/auth/v1/logout?scope=local", JSONObject(), auth().getString("access"))
        }
        db.withTransaction {
            val departing = workspace()
            writeFile("park-$id",departing)
            clearAccountAlarms(departing.getJSONArray("tasks").objects().map { it.getString("id") })
            backup.importJson((readFile("park-guest") ?: emptyWorkspace()).toString())
            listOf("account","email","session").forEach { dao.remove(it) }
        }
        _email.value = null
        _workspaceChanges.value++
    }
}
