package com.zero.todo.data.cloud

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.local.ZeroDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudAccountTest {
    @Test fun loginAndLogoutParkOfflineEditsUnderTheRightAccount() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context,ZeroDatabase::class.java).build()
        val backup = ZeroBackupManager(db,db.folderDao(),db.taskDao(),db.tagDao(),db.focusSessionDao(),context)
        val ids = mutableMapOf<String,String>()
        val service = CloudAccountRepository(db,backup,context,{ path, args, _ ->
            when (path) {
                "/auth/v1/verify" -> {
                    val email = args.getString("email")
                    JSONObject().put("user", JSONObject().put("id",ids.getOrPut(email){UUID.randomUUID().toString()}).put("email",email))
                        .put("access_token","access").put("refresh_token","refresh").put("expires_in",3600)
                }
                "/rest/v1/rpc/zero_register_profile" -> args.getString("nickname")
                else -> JSONObject()
            }
        }, {it}, {it})
        suspend fun saveTask(title: String) {
            val incoming = emptyWorkspace()
            incoming.getJSONArray("tasks").put(JSONObject().put("id","local").put("title",title))
            backup.importJson(incoming.toString())
        }
        suspend fun titles() = JSONObject(backup.exportJson()).getJSONArray("tasks").objects().map { it.getString("title") }
        try {
            saveTask("Guest")
            service.verify("a@example.test","123456")
            assertTrue(titles().isEmpty())
            assertNull(service.identity.value.nickname)
            assertNull(db.cloudState().registeredAccount())
            service.registerProfile("Mina")
            assertEquals("Mina", service.identity.value.nickname)
            service.load()
            assertEquals("Mina", service.identity.value.nickname)
            saveTask("A pending offline")
            service.logout()
            assertEquals(listOf("Guest"), titles())
            assertNull(service.identity.value.email)
            assertNull(db.cloudState().registeredAccount())
            service.verify("b@example.test","123456")
            assertTrue(titles().isEmpty())
            service.logout()
            service.verify("a@example.test","123456")
            assertEquals(listOf("A pending offline"),titles())
            assertFalse(JSONObject(backup.exportJson()).has("session"))
        } finally { db.close() }
    }

    @Test fun syncKeepsServerFieldsAndParentsBeforeNewChildren() {
        val original=JSONObject().put("id","root").put("title","Project")
        val rows=JSONArray().put(JSONObject().put("kind","tasks").put("id","root").put("project","team").put("body",original))
        val local=JSONObject(materialize(rows).toString())
        local.getJSONArray("tasks").getJSONObject(0).put("plannedDate",JSONObject.NULL)
        val edited=JSONObject(local.toString())
        edited.getJSONArray("tasks").getJSONObject(0).put("title","Updated")
        edited.getJSONArray("tasks").put(JSONObject().put("id","child").put("title","A").put("parentTaskId","root"))
        val changes=changesSince(edited,JSONObject().put("rows",rows).put("local",local)).objects()
        assertEquals(listOf("root","child"),changes.map { it.getString("id") })
        assertFalse(changes.first().getJSONObject("after").has("plannedDate"))
        assertEquals("Updated",changes.first().getJSONObject("after").getString("title"))
        assertEquals("team",changes.first().getString("project"))
    }

    @Test fun upgradeSyncsPendingChangesAgainstThePreCalendarSnapshot() {
        val original = JSONObject().put("id", "task").put("title", "Before")
        val rows = JSONArray().put(JSONObject().put("kind", "tasks").put("id", "task").put("body", original))
        val local = JSONObject(materialize(rows).toString())
        val old = JSONObject(local.toString()).apply {
            put("schemaVersion", 7)
            remove("calendarEvents")
        }
        val baseline = JSONObject().put("local", old).put("rows", rows)
        assertEquals(0, changesSince(local, baseline).length())

        local.getJSONArray("tasks").getJSONObject(0).put("title", "Offline edit")
        local.getJSONArray("calendarEvents").put(JSONObject().put("id", "event").put("title", "New event"))
        val changes = changesSince(local, baseline).objects()
        assertEquals(listOf("tasks", "calendarEvents"), changes.map { it.getString("kind") })
        assertEquals("Before", changes[0].getJSONObject("before").getString("title"))
        assertEquals("Offline edit", changes[0].getJSONObject("after").getString("title"))
        assertTrue(changes[1].isNull("before"))
        assertEquals("event", changes[1].getJSONObject("after").getString("id"))

        // Copying device data can read a guest snapshot parked before the upgrade.
        assertEquals(listOf("task"), changesSince(old, null).objects().map { it.getString("id") })
    }

    @Test fun invalidStoredSessionMapsToCloudAuthError() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java).build()
        val backup = ZeroBackupManager(db, db.folderDao(), db.taskDao(), db.tagDao(), db.focusSessionDao(), context)
        var corrupt = false
        val service = CloudAccountRepository(db, backup, context, { path, args, _ ->
            when (path) {
                "/auth/v1/verify" -> JSONObject()
                    .put("user", JSONObject().put("id", UUID.randomUUID().toString()).put("email", args.getString("email")))
                    .put("access_token", "access").put("refresh_token", "refresh").put("expires_in", 3600)
                "/rest/v1/rpc/zero_profile" -> JSONObject().put("nickname", "Mina")
                else -> JSONObject()
            }
        }, { it }, { if (corrupt) throw javax.crypto.AEADBadTagException("Key invalidated") else it })
        try {
            service.verify("a@example.test", "123456")
            corrupt = true
            val failure = runCatching { service.sync() }.exceptionOrNull()
            assertEquals("cloud_auth_error", failure?.message)
        } finally { db.close() }
    }

    @Test fun offlineModeNicknameUpdateLeaveSharingAndDeleteAccount() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java).build()
        val backup = ZeroBackupManager(db, db.folderDao(), db.taskDao(), db.tagDao(), db.focusSessionDao(), context)
        val calls = mutableListOf<Pair<String, JSONObject>>()
        val service = CloudAccountRepository(db, backup, context, { path, args, _ ->
            calls.add(path to args)
            when (path) {
                "/auth/v1/verify" -> JSONObject()
                    .put("user", JSONObject().put("id", UUID.randomUUID().toString()).put("email", args.getString("email")))
                    .put("access_token", "access").put("refresh_token", "refresh").put("expires_in", 3600)
                "/rest/v1/rpc/zero_profile" -> JSONObject().put("nickname", "Mina")
                "/rest/v1/rpc/zero_update_nickname" -> args.getString("nickname")
                "/rest/v1/rpc/zero_leave_task_access" -> true
                "/rest/v1/rpc/zero_delete_account" -> true
                else -> JSONObject()
            }
        }, { it }, { it })
        suspend fun saveGuestTask(title: String) {
            val incoming = emptyWorkspace()
            incoming.getJSONArray("tasks").put(JSONObject().put("id", "guest-1").put("title", title))
            backup.importJson(incoming.toString())
        }
        suspend fun titles() = JSONObject(backup.exportJson()).getJSONArray("tasks").objects().map { it.getString("title") }
        try {
            saveGuestTask("Offline task")
            service.load()
            assertFalse(service.identity.value.offline)
            service.enterOfflineMode()
            assertTrue(service.identity.value.offline)
            service.load()
            assertTrue(service.identity.value.offline)
            service.exitOfflineMode()
            assertFalse(service.identity.value.offline)

            service.enterOfflineMode()
            service.verify("a@example.test", "123456")
            assertFalse(service.identity.value.offline)
            assertEquals("Mina", service.identity.value.nickname)

            service.updateNickname("MinaUpdated")
            assertEquals("MinaUpdated", service.identity.value.nickname)
            assertEquals("MinaUpdated", db.cloudState().get("nickname"))

            service.leaveSharing("shared-root")
            assertTrue(calls.any { it.first == "/rest/v1/rpc/zero_leave_task_access" && it.second.getString("task_id") == "shared-root" })

            service.deleteAccount()
            assertTrue(calls.any { it.first == "/rest/v1/rpc/zero_delete_account" })
            assertNull(service.identity.value.email)
            assertNull(service.identity.value.nickname)
            assertFalse(service.identity.value.offline)
            assertEquals(listOf("Offline task"), titles())
        } finally { db.close() }
    }
}
