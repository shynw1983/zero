package com.zero.todo.data.cloud

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.backup.ZeroBackupManager
import com.zero.todo.data.local.ZeroDatabase
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONTokener
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Opt in with a local pilot, two confirmed example.test fixtures, and a loopback Mailpit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalSupabaseAccountTest {
    @Test fun twoRoomWorkspacesExchangeAnInvitationAndSharedTaskThroughSupabase() = runBlocking {
        val key = System.getenv("ZERO_LOCAL_TEST_PUBLISHABLE_KEY").orEmpty()
        assumeTrue("Local Supabase pilot is optional",key.isNotBlank())
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context,ZeroDatabase::class.java).build()
        val backup = ZeroBackupManager(db,db.folderDao(),db.taskDao(),db.tagDao(),db.focusSessionDao(),context)
        fun request(path: String, args: JSONObject, token: String?): Any {
            val conn = URL("http://127.0.0.1:54321$path").openConnection() as HttpURLConnection
            return try {
                conn.connectTimeout=15000;conn.readTimeout=45000;conn.requestMethod="POST";conn.doOutput=true
                conn.setRequestProperty("apikey",key);conn.setRequestProperty("Content-Type","application/json")
                token?.let { conn.setRequestProperty("Authorization","Bearer $it") }
                conn.outputStream.use { it.write(args.toString().toByteArray()) }
                check(conn.responseCode in 200..299) { "Local endpoint failed: $path HTTP ${conn.responseCode}" }
                val text=conn.inputStream.bufferedReader().use { it.readText() }
                if(text.isBlank()) JSONObject.NULL else JSONTokener(text).nextValue()
            } finally { conn.disconnect() }
        }
        val service = CloudAccountRepository(db,backup,context,::request,{it},{it})
        fun mail(path: String) = JSONObject(URL("http://127.0.0.1:54324/api/v1/$path").readText())
        val signedIn = mutableSetOf<String>()
        suspend fun signIn(name: String) {
            // The local mail server enforces a one-second resend interval per address.
            if (!signedIn.add(name)) kotlinx.coroutines.delay(1100)
            val email="$name@zero.example.test"
            val old=mail("messages").getJSONArray("messages").objects().map { it.getString("ID") }.toSet()
            service.send(email)
            var code: String?=null
            val until=System.currentTimeMillis()+15000
            while(code==null && System.currentTimeMillis()<until) {
                val message=mail("messages").getJSONArray("messages").objects().firstOrNull { m->
                    m.getString("ID") !in old && m.getJSONArray("To").objects().any { it.getString("Address")==email }
                }
                if(message!=null) {
                    val text=mail("message/"+message.getString("ID")).getString("Text")
                    code=Regex("\\b[0-9]{6}\\b").find(text)?.value
                }
                if(code==null)kotlinx.coroutines.delay(150)
            }
            service.verify(email,checkNotNull(code) { "Local OTP delivery timed out" })
            service.registerProfile(name)
            service.sync()
        }
        val id=UUID.randomUUID().toString()
        val privateId=UUID.randomUUID().toString()
        val childId=UUID.randomUUID().toString()
        try {
            signIn("native-b")
            service.logout()
            signIn("native-a")
            val seed=JSONObject(backup.exportJson())
            seed.getJSONArray("tasks").put(JSONObject().put("id",privateId).put("title","Personal project"))
                .put(JSONObject().put("id",id).put("title","Letter Pack $id").put("parentTaskId",privateId).put("plannedDate","2026-12-01"))
            backup.importJson(seed.toString())
            val recipient = service.findRecipient("native-b").id
            assertTrue(service.sendInvitation(id,recipient))
            assertFalse(id in service.sharedTaskIds.value)
            val pending = service.sharing(id).entries.single()
            assertEquals("native-b",pending.name)
            assertEquals(id,pending.source)
            assertTrue(pending.pending)
            assertTrue(service.sendInvitation(id,recipient))
            assertEquals(listOf(pending),service.sharing(id).entries)
            assertTrue(service.removeAccess(id,pending).entries.isEmpty())
            assertTrue(service.sendInvitation(id,recipient))
            service.logout()
            signIn("native-b")
            val invitation = service.invitations.value.single { it.title == "Letter Pack $id" && it.sender == "native-a" }
            service.join(invitation.token)
            assertTrue(id in service.sharedTaskIds.value)
            assertFalse(service.sharing(id).canManage)
            assertTrue(service.invitations.value.none { it.token == invitation.token })
            val received=JSONObject(backup.exportJson())
            val rows=received.getJSONArray("tasks").objects()
            assertTrue(rows.none {it.getString("id")==privateId})
            val project=rows.single {it.getString("id")==id}
            assertTrue(project.isNull("plannedDate"))
            assertTrue(project.isNull("parentTaskId"))
            received.getJSONArray("tasks").put(JSONObject().put("id",childId).put("title","New child").put("parentTaskId",id))
            project.put("title","Edited on Android")
            backup.importJson(received.toString())
            service.sync()
            service.logout()
            signIn("native-a")
            val ownerTasks=JSONObject(backup.exportJson()).getJSONArray("tasks").objects()
            val result=ownerTasks.single {it.getString("id")==id}
            assertEquals(privateId,result.getString("parentTaskId"))
            assertEquals(id,ownerTasks.single {it.getString("id")==childId}.getString("parentTaskId"))
            assertEquals("Edited on Android",result.getString("title"))
            assertEquals("2026-12-01",result.getString("plannedDate"))
            assertTrue(service.sharedTaskIds.value.containsAll(listOf(id, childId)))
            assertFalse(privateId in service.sharedTaskIds.value)
            val reopened = CloudAccountRepository(db,backup,context,::request,{it},{it})
            reopened.load()
            assertEquals(service.sharedTaskIds.value,reopened.sharedTaskIds.value)
            val member = service.sharing(id).entries.single()
            assertFalse(member.pending)
            val foundByEmail = service.findRecipient("native-b@zero.example.test")
            assertEquals(foundByEmail.nickname,member.name)
            assertFalse(service.sendInvitation(id,foundByEmail.id))
            assertEquals(listOf(member),service.sharing(id).entries)
            assertEquals(id,service.sharing(childId).entries.single().source)
            assertTrue(service.removeAccess(id,member).entries.isEmpty())
            assertFalse(id in service.sharedTaskIds.value)
            assertFalse(childId in service.sharedTaskIds.value)
            service.logout()
            signIn("native-b")
            assertFalse(id in service.sharedTaskIds.value)
            val remaining = JSONObject(backup.exportJson()).getJSONArray("tasks").objects()
            assertTrue(remaining.none { it.getString("id") in setOf(id,childId) })
        } finally {db.close()}
    }
}
