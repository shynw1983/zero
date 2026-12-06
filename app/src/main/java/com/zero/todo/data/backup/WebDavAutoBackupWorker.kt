package com.zero.todo.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface WebDavAutoBackupEntryPoint {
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
        val scope = inputData.getString("workspace") ?: return Result.success()
        val backups = entry.backupManager()
        val (config, json) = backups.webDavExport(scope, automatic = true) ?: return Result.success()
        val pushed = entry.webDavSyncManager().pushBackup(config, json)
        return if (pushed.isSuccess) {
            backups.webDav.recordSuccess(config)
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "zero_webdav_auto_backup"

        fun schedule(context: Context, scope: String?, interval: Int) {
            val manager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
            if (scope == null || interval <= 0) {
                manager.cancelUniqueWork(WORK_NAME).result.get()
                return
            }
            val hours = interval.coerceIn(24, 168).toLong()
            val scheduleTag = "workspace:$scope:$hours"
            val current = manager.getWorkInfosForUniqueWork(WORK_NAME).get()
            if (current.any { !it.state.isFinished && scheduleTag in it.tags }) return
            val request = PeriodicWorkRequestBuilder<WebDavAutoBackupWorker>(hours, TimeUnit.HOURS)
                .addTag(scheduleTag)
                .setInputData(workDataOf("workspace" to scope))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .build()
            manager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.REPLACE,
                request
            ).result.get()
        }
    }
}
