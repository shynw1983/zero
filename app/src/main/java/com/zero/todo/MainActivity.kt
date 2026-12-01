package com.zero.todo

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zero.todo.core.common.SharedCapturePayload
import com.zero.todo.core.common.ZeroShareIntentParser
import com.zero.todo.data.preferences.SharedPrefsUserPreferencesRepository
import com.zero.todo.domain.model.AppLanguage
import com.zero.todo.domain.model.WorkspaceMode
import com.zero.todo.feature.account.AccountEntry
import com.zero.todo.feature.folder.NavigationDestination
import com.zero.todo.feature.main.WidgetLaunchArgs
import com.zero.todo.feature.main.ZeroAppRoot
import com.zero.todo.widget.ZeroWidgetIntents
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var widgetLaunchArgs by mutableStateOf<WidgetLaunchArgs?>(null)
    private var sharedCapturePayload by mutableStateOf<SharedCapturePayload?>(null)

    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences(
            SharedPrefsUserPreferencesRepository.PREFS_NAME,
            Context.MODE_PRIVATE
        )
        val savedLanguage = AppLanguage.fromStorage(
            prefs.getString("app_language", AppLanguage.SYSTEM.name)
        )
        val tag = savedLanguage.languageTag
        val wrapped = if (tag != null) {
            val locale = Locale.forLanguageTag(tag)
            Locale.setDefault(locale)
            val config = Configuration(newBase.resources.configuration).apply {
                setLocale(locale)
                setLocales(LocaleList(locale))
            }
            newBase.createConfigurationContext(config)
        } else {
            newBase
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleIntent(intent)
        setContent {
            AccountEntry {
                ZeroAppRoot(
                    widgetLaunchArgs = widgetLaunchArgs,
                    sharedCapturePayload = sharedCapturePayload,
                    onWidgetHandled = { widgetLaunchArgs = null },
                    onCaptureHandled = { sharedCapturePayload = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        var destKey = intent.getStringExtra(ZeroWidgetIntents.EXTRA_DESTINATION_KEY)
        val taskId = intent.getStringExtra(ZeroWidgetIntents.EXTRA_TASK_ID)
        var quickInput = intent.getBooleanExtra(ZeroWidgetIntents.EXTRA_LAUNCH_QUICK_INPUT, false)
        var workspaceMode: WorkspaceMode? = null
        var launchTriage = false
        when (action) {
            ACTION_SHORTCUT_CAPTURE -> {
                workspaceMode = WorkspaceMode.VAULT
                if (destKey.isNullOrBlank()) destKey = NavigationDestination.Inbox.toStorageKey()
                quickInput = true
            }
            ACTION_SHORTCUT_NOW -> {
                workspaceMode = WorkspaceMode.NOW
            }
            ACTION_SHORTCUT_TRIAGE -> {
                workspaceMode = WorkspaceMode.VAULT
                launchTriage = true
            }
        }
        if (destKey != null || taskId != null || quickInput || workspaceMode != null || launchTriage) {
            widgetLaunchArgs = WidgetLaunchArgs(
                id = System.nanoTime(),
                destinationKey = destKey,
                taskId = taskId,
                launchQuickInput = quickInput,
                launchWorkspaceMode = workspaceMode,
                launchTriage = launchTriage
            )
        }
        ZeroShareIntentParser.extract(intent)?.let { shared ->
            sharedCapturePayload = shared
        }
    }

    companion object {
        const val ACTION_SHORTCUT_CAPTURE = "com.zero.todo.ACTION_SHORTCUT_CAPTURE"
        const val ACTION_SHORTCUT_NOW = "com.zero.todo.ACTION_SHORTCUT_NOW"
        const val ACTION_SHORTCUT_TRIAGE = "com.zero.todo.ACTION_SHORTCUT_TRIAGE"
    }
}
