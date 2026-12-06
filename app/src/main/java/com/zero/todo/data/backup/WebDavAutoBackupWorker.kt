package com.zero.todo.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zero.todo.data.preferences.UserPreferencesRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WebDavAutoBackupEntryPoint {
    fun userPreferencesRepository(): UserPreferencesRepository
    fun backupManager(): ZeroBackupManager
    fun webDavSyncManager(): WebDavSyncManager
}

class WebDavAutoBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(
            applicationContext,
            WebDavAutoBackupEntryPoint::class.java
        )
        val prefsRepo = entry.userPreferencesRepository()
        val config = prefsRepo.preferences.value.webDavConfig
        if (!config.isConfigured || config.autoBackupIntervalHours <= 0) {
            return Result.success()
        }
        val json = entry.backupManager().exportJson()
        val pushed = entry.webDavSyncManager().pushBackup(config, json)
        return if (pushed.isSuccess) {
            prefsRepo.setWebDavConfig(config.copy(lastAutoBackupAt = System.currentTimeMillis()))
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "zero_webdav_auto_backup"

        fun schedule(context: Context, config: WebDavConfig) {
            val manager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            if (!config.isConfigured || config.autoBackupIntervalHours <= 0) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }
            val hours = config.autoBackupIntervalHours.coerceIn(24, 168).toLong()
            val request = PeriodicWorkRequestBuilder<WebDavAutoBackupWorker>(hours, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            @Suppress("DEPRECATION")
            manager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                request
            )
        }
    }
}
