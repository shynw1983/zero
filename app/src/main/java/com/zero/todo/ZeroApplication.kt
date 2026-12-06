package com.zero.todo

import android.app.Application
import com.zero.todo.core.designsystem.AppIconSwitcher
import com.zero.todo.core.notification.ZeroNotificationHelper
import com.zero.todo.data.backup.WebDavAutoBackupWorker
import com.zero.todo.data.preferences.UserPreferencesRepository
import dagger.hilt.android.HiltAndroidApp
import com.zero.todo.data.backup.ZeroBackupManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ZeroApplication : Application() {

    @Inject lateinit var userPreferencesRepository: UserPreferencesRepository
    @Inject lateinit var backups: ZeroBackupManager
    @Inject lateinit var appIconSwitcher: AppIconSwitcher

    override fun onCreate() {
        super.onCreate()
        ZeroNotificationHelper.ensureChannels(this)
        // Keep launcher icon aligned with saved accent (no-op when already in sync)
        appIconSwitcher.syncAccentIcon(userPreferencesRepository.preferences.value.accent)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            backups.webDav.configs.map { it.ownerScope to (if (it.isConfigured) it.autoBackupIntervalHours else 0) }
                .distinctUntilChanged().collect { (scope, interval) ->
                    WebDavAutoBackupWorker.schedule(this@ZeroApplication, scope, interval)
                }
        }
    }
}
