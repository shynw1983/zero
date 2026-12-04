package com.zero.todo.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zero.todo.data.local.dao.CalendarEventDao
import com.zero.todo.data.local.dao.FocusSessionDao
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.local.dao.TagDao
import com.zero.todo.data.local.dao.TaskDao
import com.zero.todo.data.local.entity.CalendarEventEntity
import com.zero.todo.data.local.entity.FocusSessionEntity
import com.zero.todo.data.local.entity.FolderEntity
import com.zero.todo.data.local.entity.TagEntity
import com.zero.todo.data.local.entity.TagPlaceEntity
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.local.entity.TaskAttachmentEntity
import com.zero.todo.data.local.entity.TaskTagCrossRef

@Database(
    entities = [
        com.zero.todo.data.cloud.CloudState::class,
        FolderEntity::class,
        TaskEntity::class,
        TaskAttachmentEntity::class,
        TagEntity::class,
        TagPlaceEntity::class,
        TaskTagCrossRef::class,
        FocusSessionEntity::class,
        CalendarEventEntity::class
    ],
    version = 11,
    exportSchema = true
)
abstract class ZeroDatabase : RoomDatabase() {
    abstract fun cloudState(): com.zero.todo.data.cloud.CloudStateDao
    abstract fun folderDao(): FolderDao
    abstract fun taskDao(): TaskDao
    abstract fun tagDao(): TagDao
    abstract fun focusSessionDao(): FocusSessionDao
    abstract fun calendarEventDao(): CalendarEventDao

    companion object {
        const val DATABASE_NAME = "zero_todo.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN firstStep TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tasks ADD COLUMN firstStepCompleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN estimatedMinutes INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tags ADD COLUMN parentId TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE tags ADD COLUMN isExpanded INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tags_parentId ON tags(parentId)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tags ADD COLUMN isPlaceTag INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tags ADD COLUMN placeTriggerMode TEXT NOT NULL DEFAULT 'ENTER'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tag_places (
                        id TEXT NOT NULL PRIMARY KEY,
                        tagId TEXT NOT NULL,
                        label TEXT NOT NULL,
                        address TEXT NOT NULL DEFAULT '',
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        radiusMeters INTEGER NOT NULL DEFAULT 150,
                        isEnabled INTEGER NOT NULL DEFAULT 1,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(tagId) REFERENCES tags(id) ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tag_places_tagId ON tag_places(tagId)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN placeTriggerOverride TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tags ADD COLUMN sortOrder INTEGER")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN reminderDisabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE tasks ADD COLUMN recurrenceAnchor INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plannedDate TEXT")
                db.execSQL("ALTER TABLE tasks ADD COLUMN plannedStartMinute INTEGER")
                db.execSQL("ALTER TABLE tasks ADD COLUMN deferCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE tasks SET reminderDisabled = 1 WHERE dueDate IS NOT NULL AND isAllDay = 0 AND reminderAt IS NULL")
                db.execSQL("UPDATE tasks SET recurrenceAnchor = dueDate WHERE recurrenceRule IS NOT NULL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS task_attachments (" +
                        "taskId TEXT NOT NULL PRIMARY KEY, jpeg BLOB NOT NULL, " +
                        "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS cloud_state (name TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN projectStartMonth TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN installmentReminderRule TEXT")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS calendar_events (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        startMillis INTEGER NOT NULL,
                        endMillis INTEGER NOT NULL,
                        isAllDay INTEGER NOT NULL DEFAULT 0,
                        location TEXT NOT NULL DEFAULT '',
                        locationLatitude REAL,
                        locationLongitude REAL,
                        notes TEXT NOT NULL DEFAULT '',
                        url TEXT NOT NULL DEFAULT '',
                        colorKey TEXT NOT NULL DEFAULT 'ACCENT',
                        recurrenceRule TEXT,
                        reminderMinutesBefore INTEGER DEFAULT 15,
                        createdAt INTEGER NOT NULL DEFAULT 0,
                        updatedAt INTEGER NOT NULL DEFAULT 0,
                        isDeleted INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_calendar_events_startMillis ON calendar_events(startMillis)")
            }
        }
    }
}
