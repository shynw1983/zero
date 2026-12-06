package com.zero.todo.data.local

import android.content.Context
import androidx.room.Room
import com.zero.todo.data.local.dao.CalendarEventDao
import com.zero.todo.data.local.dao.FocusSessionDao
import com.zero.todo.data.local.dao.FolderDao
import com.zero.todo.data.local.dao.SyncedPreferenceDao
import com.zero.todo.data.local.dao.TagDao
import com.zero.todo.data.local.dao.TaskCommentDao
import com.zero.todo.data.local.dao.TaskDao
import com.zero.todo.data.local.dao.TaskFileDao
import com.zero.todo.data.local.dao.TaskTemplateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideZeroDatabase(@ApplicationContext context: Context): ZeroDatabase =
        Room.databaseBuilder(
            context,
            ZeroDatabase::class.java,
            ZeroDatabase.DATABASE_NAME
        )
            .addMigrations(
                ZeroDatabase.MIGRATION_1_2,
                ZeroDatabase.MIGRATION_2_3,
                ZeroDatabase.MIGRATION_3_4,
                ZeroDatabase.MIGRATION_4_5,
                ZeroDatabase.MIGRATION_5_6,
                ZeroDatabase.MIGRATION_6_7,
                ZeroDatabase.MIGRATION_7_8,
                ZeroDatabase.MIGRATION_8_9,
                ZeroDatabase.MIGRATION_9_10,
                ZeroDatabase.MIGRATION_10_11,
                ZeroDatabase.MIGRATION_11_12
            )
            .build()

    @Provides
    fun provideFolderDao(database: ZeroDatabase): FolderDao = database.folderDao()

    @Provides
    fun provideTaskDao(database: ZeroDatabase): TaskDao = database.taskDao()

    @Provides
    fun provideTagDao(database: ZeroDatabase): TagDao = database.tagDao()

    @Provides
    fun provideFocusSessionDao(database: ZeroDatabase): FocusSessionDao = database.focusSessionDao()

    @Provides
    fun provideCalendarEventDao(database: ZeroDatabase): CalendarEventDao = database.calendarEventDao()

    @Provides
    fun provideTaskFileDao(database: ZeroDatabase): TaskFileDao = database.taskFileDao()

    @Provides
    fun provideTaskTemplateDao(database: ZeroDatabase): TaskTemplateDao = database.taskTemplateDao()

    @Provides
    fun provideSyncedPreferenceDao(database: ZeroDatabase): SyncedPreferenceDao = database.syncedPreferenceDao()

    @Provides
    fun provideTaskCommentDao(database: ZeroDatabase): TaskCommentDao = database.taskCommentDao()
}
