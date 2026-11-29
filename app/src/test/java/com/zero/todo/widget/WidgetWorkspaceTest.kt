package com.zero.todo.widget

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.zero.todo.data.cloud.CloudState
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.data.local.entity.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetWorkspaceTest {
    @Test fun delayedWidgetActionsCannotChangeAnotherWorkspacesCopyOfTheSameTask() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, ZeroDatabase::class.java).build()
        try {
            val task = TaskEntity(id = "shared-id", title = "Guest")
            db.taskDao().upsertTask(task)
            val guest = db.widgetWorkspace()
            assertTrue(guest.tasks.isEmpty())
            assertNull(db.inWidgetWorkspace(guest.id) { true })
            db.withTransaction {
                db.cloudState().put(CloudState("account", "account-a"))
                db.cloudState().put(CloudState("session", "fixture"))
                db.cloudState().put(CloudState("nickname", "Alice"))
                db.taskDao().upsertTask(task.copy(title = "Account A"))
            }
            val signedIn = db.widgetWorkspace()
            assertEquals("account-a", signedIn.id)
            assertEquals("Account A", signedIn.tasks.single().task.title)
            assertNull(db.inWidgetWorkspace(guest.id) { db.taskDao().updateCompletion(task.id, true, 10L, 10L) })
            assertFalse(db.taskDao().getTaskById(task.id)!!.isCompleted)
            db.inWidgetWorkspace(signedIn.id) { db.taskDao().updateCompletion(task.id, true, 20L, 20L) }
            assertTrue(db.taskDao().getTaskById(task.id)!!.isCompleted)
            db.cloudState().put(CloudState("account", "account-b"))
            assertNull(db.inWidgetWorkspace(signedIn.id) { db.taskDao().updateCompletion(task.id, false, null, 21L) })
            assertTrue(db.taskDao().getTaskById(task.id)!!.isCompleted)
        } finally {
            db.close()
        }
    }
}
