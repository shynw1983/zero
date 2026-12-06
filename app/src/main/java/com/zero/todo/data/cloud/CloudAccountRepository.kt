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

data class PendingTaskInvitation(val token: String, val title: String, val sender: String)

data class AccountIdentity(
    val loaded: Boolean = false,
    val email: String? = null,
    val nickname: String? = null,
    val offline: Boolean = false,
    val accountId: String? = null
)
data class RecipientProfile(val id: String, val nickname: String)

data class SharingEntry(
    val handle: String,
    val name: String,
    val pending: Boolean,
    val source: String,
    val sourceTitle: String,
    val role: String = "editor"
)
data class TaskSharing(val owner: String, val canManage: Boolean, val entries: List<SharingEntry>)

private fun JSONObject.taskSharing(): TaskSharing = TaskSharing(getString("owner"), getBoolean("canManage"),
    getJSONArray("entries").objects().map {
        SharingEntry(
            handle = it.getString("handle"),
            name = it.getString("name"),
            pending = it.getBoolean("pending"),
            source = it.getString("source"),
            sourceTitle = it.getString("sourceTitle"),
            role = it.optString("role", "editor").ifBlank { "editor" }
        )
    })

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
    private val _identity = MutableStateFlow(AccountIdentity())
    val identity = _identity.asStateFlow()
    private val _invitations = MutableStateFlow<List<PendingTaskInvitation>>(emptyList())
    val invitations = _invitations.asStateFlow()
    private val _sharedTaskIds = MutableStateFlow<Set<String>>(emptySet())
    val sharedTaskIds = _sharedTaskIds.asStateFlow()
    private val _readOnlyTaskIds = MutableStateFlow<Set<String>>(emptySet())
    val readOnlyTaskIds = _readOnlyTaskIds.asStateFlow()
    private val _lastSyncedAt = MutableStateFlow<Long?>(null)
    val lastSyncedAt = _lastSyncedAt.asStateFlow()
    private val _realtimeConnected = MutableStateFlow(false)
    val realtimeConnected = _realtimeConnected.asStateFlow()

    fun setRealtimeConnected(connected: Boolean) {
        _realtimeConnected.value = connected
    }

    suspend fun realtimeAccessToken(): String? = runCatching {
        serialized {
            if (dao.registeredAccount() == null) null else auth().getString("access")
        }
    }.getOrNull()

    suspend fun localWorkspaceCounts(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val tasksCount = db.taskDao().getAllTasksSnapshot().count { !it.isDeleted }
        val foldersCount = db.folderDao().getActiveFolders().size
        tasksCount to foldersCount
    }

    private fun sharedIds(cache: JSONObject?): Set<String> {
        val ids = cache?.optJSONArray("ids") ?: return emptySet()
        return (0 until ids.length()).mapTo(mutableSetOf()) { ids.getString(it) }
    }
    private fun readOnlyIds(cache: JSONObject?): Set<String> {
        val ids = cache?.optJSONArray("readOnlyIds") ?: return emptySet()
        return (0 until ids.length()).mapTo(mutableSetOf()) { ids.getString(it) }
    }
    private suspend fun sharingCache(id: String) = dao.get("sharing-$id")?.let(::JSONObject)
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
    private suspend fun repairLegacyFolders() = db.withTransaction {
        val key = "subtask-folders-v1-" + (dao.get("account") ?: "guest")
        if (dao.get(key) == null && db.taskDao().hasActiveTasks()) {
            db.taskDao().fillMissingSubtaskFolders(System.currentTimeMillis())
            dao.put(CloudState(key, "done"))
        }
    }

    suspend fun load() = serialized {
        repairLegacyFolders()
        val email = dao.get("email").takeIf { dao.get("session") != null }
        val offline = email == null && dao.get("offline_mode") == "1"
        val accountId = if (email != null) dao.get("account") else null
        val cache = accountId?.let { sharingCache(it) }
        _sharedTaskIds.value = sharedIds(cache)
        _readOnlyTaskIds.value = readOnlyIds(cache)
        _identity.value = AccountIdentity(true, email, email?.let { dao.get("nickname") }, offline, accountId)
    }
    suspend fun enterOfflineMode() = serialized {
        dao.put(CloudState("offline_mode", "1"))
        _invitations.value = emptyList()
        _sharedTaskIds.value = emptySet()
        _readOnlyTaskIds.value = emptySet()
        _identity.value = AccountIdentity(loaded = true, offline = true)
        _workspaceChanges.value++
    }
    suspend fun exitOfflineMode() = serialized {
        dao.remove("offline_mode")
        _identity.value = AccountIdentity(loaded = true, offline = false)
        _workspaceChanges.value++
    }
    private fun nicknameOf(profile: JSONObject) = if (profile.isNull("nickname")) null else profile.getString("nickname")
    suspend fun restoreProfile() = serialized {
        val name = nicknameOf(rpc("profile", JSONObject()) as JSONObject)
        if (name != null) saveNickname(name)
    }
    private suspend fun saveNickname(name: String) {
        dao.put(CloudState("nickname", name))
        _identity.value = AccountIdentity(true, dao.get("email"), name, false, dao.get("account"))
        _workspaceChanges.value++
        com.zero.todo.widget.ZeroWidgetUpdater.refreshIdentity(context)
    }
    suspend fun registerProfile(name: String) = serialized {
        saveNickname(rpc("register_profile", JSONObject().put("nickname", name.trim())) as String)
    }
    suspend fun updateNickname(name: String) = serialized {
        saveNickname(rpc("update_nickname", JSONObject().put("nickname", name.trim())) as String)
    }
    suspend fun send(email: String, register: Boolean = false) = serialized {
        request("/auth/v1/otp", JSONObject().put("email", email.trim()).put("create_user", register), null)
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
        val nickname = nicknameOf(request("/rest/v1/rpc/zero_profile", JSONObject(), auth.getString("access")) as JSONObject)
        db.withTransaction {
            val id = auth.getString("id")
            val oldId = dao.get("account")
            if (oldId != id) {
                val departing = workspace()
                writeFile("park-"+(oldId ?: "guest"), departing)
                clearAccountAlarms(departing.getJSONArray("tasks").objects().map { it.getString("id") })
                backup.importJson((readFile("park-$id") ?: emptyWorkspace()).toString())
            }
            if (nickname == null) dao.remove("nickname") else dao.put(CloudState("nickname", nickname))
            dao.remove("offline_mode")
            dao.put(CloudState("account",id))
            dao.put(CloudState("email",auth.getString("email")))
            dao.put(CloudState("session",seal(auth.toString())))
            repairLegacyFolders()
        }
        val accountCache = sharingCache(auth.getString("id"))
        _invitations.value = emptyList()
        _sharedTaskIds.value = sharedIds(accountCache)
        _readOnlyTaskIds.value = readOnlyIds(accountCache)
        _identity.value = AccountIdentity(true, auth.getString("email"), nickname, offline = false, accountId = auth.getString("id"))
        _workspaceChanges.value++
        com.zero.todo.widget.ZeroWidgetUpdater.refreshIdentity(context)
    }

    private suspend fun auth(): JSONObject {
        val session = runCatching {
            JSONObject(open(checkNotNull(dao.get("session")) { "cloud_auth_error" }))
        }.getOrElse { error("cloud_auth_error") }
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
        val id = dao.registeredAccount() ?: return
        val baseline = readFile("base-$id")
        val local = workspace()
        val known = if (reset) JSONObject() else baseline?.optJSONObject("versions") ?: JSONObject()
        known.put("_sharing", if (reset) "" else sharingCache(id)?.optString("stamp").orEmpty())
        val result = rpc("sync", JSONObject()
            .put("changes", if (reset) JSONArray() else changesSince(local,baseline))
            .put("known", known)) as JSONObject
        _invitations.value = result.optJSONArray("invitations")?.objects().orEmpty().map {
            PendingTaskInvitation(it.getString("token"), it.getString("title"), it.getString("sender"))
        }
        result.remove("invitations")
        val rows = result.optJSONArray("rows")
        val roIds = result.optJSONArray("readOnlyTaskIds") ?: JSONArray()
        val shared = result.optJSONArray("sharedTaskIds")?.let {
            JSONObject().put("ids", it).put("readOnlyIds", roIds).put("stamp", result.getJSONObject("versions").getString("_sharing"))
        }
        if (rows == null && shared == null) {
            _lastSyncedAt.value = System.currentTimeMillis()
            return
        }
        result.remove("sharedTaskIds")
        result.remove("readOnlyTaskIds")
        db.withTransaction {
            if (rows != null) {
                // UI and widget edits made while the request was in flight must survive.
                check(changesSince(workspace(),JSONObject().put("rows",JSONArray()).put("local",local)).length()==0) { "cloud_retry" }
                backup.importJson(materialize(rows).toString(),saveRestorePoint=reset)
                writeFile("base-$id", result.put("local",workspace()))
                repairLegacyFolders()
            }
            if (shared != null) dao.put(CloudState("sharing-$id", shared.toString()))
        }
        _lastSyncedAt.value = System.currentTimeMillis()
        if (shared != null) {
            _sharedTaskIds.value = sharedIds(shared)
            _readOnlyTaskIds.value = readOnlyIds(shared)
        }
        if (rows != null) {
            _workspaceChanges.value++
            com.zero.todo.widget.ZeroWidgetUpdater.refreshTasks(context)
        }
    }
    suspend fun copyGuest() = serialized {
        check(dao.registeredAccount() != null)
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
        com.zero.todo.widget.ZeroWidgetUpdater.refreshTasks(context)
        syncLocked()
    }
    suspend fun sharing(task: String): TaskSharing = serialized {
        val args = JSONObject().put("task_id", task)
        val result = try { rpc("task_sharing", args) } catch (failure: IllegalStateException) {
            if (failure.message != "cloud_scope_error") throw failure
            syncLocked()
            rpc("task_sharing", args)
        }
        (result as JSONObject).taskSharing()
    }
    suspend fun removeAccess(task: String, entry: SharingEntry): TaskSharing = serialized {
        require(entry.source == task)
        (rpc("remove_task_access", JSONObject().put("task_id", task).put("handle", entry.handle)
            .put("pending", entry.pending)) as JSONObject).taskSharing().also {
                if (!entry.pending) try { syncLocked() }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { /* Foreground sync retries the committed removal. */ }
            }
    }
    suspend fun findRecipient(lookup: String): RecipientProfile = serialized {
        val person = rpc("find_recipient", JSONObject().put("lookup", lookup.trim())) as JSONObject
        RecipientProfile(person.getString("id"), person.getString("nickname"))
    }
    suspend fun sendInvitation(task: String, recipient: String, role: String = "editor"): Boolean = serialized {
        syncLocked()
        rpc("invite_person", JSONObject().put("task_id", task).put("recipient_id", recipient).put("invite_role", role)) as Boolean
    }
    suspend fun updateMemberRole(task: String, handle: String, role: String): TaskSharing = serialized {
        (rpc("update_member_role", JSONObject().put("task_id", task).put("handle", handle).put("role", role)) as JSONObject).taskSharing().also {
            try { syncLocked() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) {}
        }
    }
    suspend fun getOrRotateCalendarFeed(rotate: Boolean = false): String = serialized {
        rpc("calendar_feed", JSONObject().put("rotate", rotate)) as String
    }
    suspend fun join(link: String) = serialized {
        val token = link.trim().substringAfterLast("#invite=")
        require(runCatching { UUID.fromString(token).toString().equals(token,true) }.getOrDefault(false)) { "cloud_invite_invalid" }
        rpc("join",JSONObject().put("invitation",token))
        _invitations.value = _invitations.value.filterNot { it.token == token }
        syncLocked()
    }
    suspend fun leaveSharing(task: String) = serialized {
        rpc("leave_task_access", JSONObject().put("task_id", task))
        syncLocked()
    }
    suspend fun deleteAccount() = serialized {
        rpc("delete_account", JSONObject())
        val id = dao.get("account")
        db.withTransaction {
            val departing = workspace()
            clearAccountAlarms(departing.getJSONArray("tasks").objects().map { it.getString("id") })
            backup.importJson((readFile("park-guest") ?: emptyWorkspace()).toString())
            if (id != null) {
                listOf("park-$id", "base-$id", "sharing-$id", "subtask-folders-v1-$id", "webdav:$id").forEach { dao.remove(it) }
            }
            listOf("account", "email", "session", "nickname", "offline_mode").forEach { dao.remove(it) }
        }
        if (id != null) {
            listOf("park-$id", "base-$id").forEach { name ->
                listOf("a", "b").forEach { slot ->
                    File(context.noBackupFilesDir, "cloud-$name-$slot.json").delete()
                }
            }
        }
        _invitations.value = emptyList()
        _sharedTaskIds.value = emptySet()
        _readOnlyTaskIds.value = emptySet()
        _lastSyncedAt.value = null
        _realtimeConnected.value = false
        _identity.value = AccountIdentity(loaded = true)
        _workspaceChanges.value++
        com.zero.todo.widget.ZeroWidgetUpdater.refreshIdentity(context)
    }
    suspend fun logout() {
        val token = serialized {
            val id = dao.get("account") ?: return@serialized null
            val access = runCatching { JSONObject(open(checkNotNull(dao.get("session")))).getString("access") }.getOrNull()
            db.withTransaction {
                val departing = workspace()
                writeFile("park-$id", departing)
                clearAccountAlarms(departing.getJSONArray("tasks").objects().map { it.getString("id") })
                backup.importJson((readFile("park-guest") ?: emptyWorkspace()).toString())
                listOf("account", "email", "session", "nickname", "offline_mode").forEach { dao.remove(it) }
            }
            _invitations.value = emptyList()
            _sharedTaskIds.value = emptySet()
            _readOnlyTaskIds.value = emptySet()
            _lastSyncedAt.value = null
            _realtimeConnected.value = false
            _identity.value = AccountIdentity(loaded = true)
            _workspaceChanges.value++
            com.zero.todo.widget.ZeroWidgetUpdater.refreshIdentity(context)
            access
        }
        if (token != null) withContext(Dispatchers.IO) {
            runCatching { request("/auth/v1/logout?scope=local", JSONObject(), token) }
        }
    }
}
