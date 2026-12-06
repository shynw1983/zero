package com.zero.todo.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.zero.todo.BuildConfig
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.data.cloud.CloudAccountRepository
import com.zero.todo.data.preferences.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(
    val account: CloudAccountRepository,
    val preferences: UserPreferencesRepository
) : ViewModel() {
    val status = MutableStateFlow(0)
    fun signOut(beforeSwitch: () -> Unit) {
        viewModelScope.launch { runAction(0) { beforeSwitch(); account.logout() } }
    }

    suspend fun runAction(result: Int, action: suspend () -> Unit) {
        try {
            action()
            status.value = result
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            status.value = accountError(error)
        }
    }
}

internal fun accountError(error: Exception): Int = when (error.message) {
    "cloud_nickname_taken" -> R.string.cloud_nickname_taken
    "cloud_nickname_invalid" -> R.string.cloud_nickname_invalid
    "cloud_auth_error" -> R.string.cloud_auth_error
    "cloud_scope_error" -> R.string.cloud_scope_error
    "cloud_access" -> R.string.cloud_access
    "cloud_invite_invalid" -> R.string.cloud_invite_invalid
    "cloud_recipient_error" -> R.string.cloud_recipient_error
    "cloud_rate_limit" -> R.string.cloud_rate_limit
    "cloud_conflict" -> R.string.cloud_conflict
    "cloud_retry" -> R.string.cloud_retry
    "cloud_upgrade_required" -> R.string.cloud_upgrade_required
    else -> R.string.cloud_service_error
}

@Composable
fun ForegroundAccountSync(onWorkspaceChanged: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    val owner = LocalLifecycleOwner.current
    val changes by vm.account.workspaceChanges.collectAsStateWithLifecycle()
    LaunchedEffect(changes) { if (changes > 0) onWorkspaceChanged() }
    val identity by vm.account.identity.collectAsStateWithLifecycle()
    LaunchedEffect(owner, identity.email, identity.nickname) {
        if (identity.nickname != null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val realtimeSignals = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            val realtimeJob = launch {
                if (BuildConfig.SUPABASE_URL.isNotEmpty() && BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotEmpty()) {
                    val client = com.zero.todo.data.cloud.SupabaseRealtimeClient(
                        baseUrl = BuildConfig.SUPABASE_URL,
                        publishableKey = BuildConfig.SUPABASE_PUBLISHABLE_KEY,
                        accessTokenProvider = { vm.account.realtimeAccessToken() },
                        onConnectionChanged = { vm.account.setRealtimeConnected(it) },
                        onSignal = { realtimeSignals.trySend(Unit) }
                    )
                    client.runForever()
                }
            }
            val signalSyncJob = launch {
                for (ignored in realtimeSignals) {
                    delay(250)
                    vm.runAction(R.string.cloud_synced) { vm.account.sync() }
                }
            }
            try {
                while (true) {
                    vm.runAction(R.string.cloud_synced) { vm.account.sync() }
                    delay(if (vm.account.realtimeConnected.value) 45_000L else 15_000L)
                }
            } finally {
                realtimeJob.cancel()
                signalSyncJob.cancel()
                realtimeSignals.close()
                vm.account.setRealtimeConnected(false)
            }
        }
    }
}

@Composable
fun AccountSettings(
    beforeSwitch: () -> Unit,
    onExportLocalBackup: (() -> Unit)? = null,
    vm: AccountViewModel = hiltViewModel()
) {
    val zc = ZeroTheme.colors
    if (BuildConfig.SUPABASE_URL.isEmpty()) {
        Text(stringResource(R.string.cloud_unconfigured), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
        return
    }
    val account = vm.account
    val status by vm.status.collectAsStateWithLifecycle()
    val lastSyncedAt by account.lastSyncedAt.collectAsStateWithLifecycle()
    val realtimeConnected by account.realtimeConnected.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun run(result: Int, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { vm.runAction(result, block) } finally { busy = false } }
    }
    val identity by account.identity.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var feedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var feedStatusRes by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableIntStateOf(0) }
    var localCounts by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(confirm) {
        localCounts = if (confirm == R.string.cloud_resolve) {
            runCatching { account.localWorkspaceCounts() }.getOrNull()
        } else null
    }
    var editingNickname by rememberSaveable { mutableStateOf(false) }
    var nicknameDraft by rememberSaveable(identity.nickname) { mutableStateOf(identity.nickname.orEmpty()) }
    var nicknameError by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (identity.email != null) {
            Column(
                modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(zc.surface)
                    .hairlineBorder(shape = ZeroCardShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(identity.nickname.orEmpty(), style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                Text(identity.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                InvitationInbox(vm)
                if (status != 0) {
                    val isError = status != R.string.cloud_synced && status != R.string.cloud_nickname_updated
                    val statusLabel = if (status == R.string.cloud_synced && lastSyncedAt != null) {
                        val stamp = remember(lastSyncedAt) {
                            java.time.Instant.ofEpochMilli(lastSyncedAt!!)
                                .atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
                        }
                        stringResource(if (realtimeConnected) R.string.cloud_synced_realtime else R.string.cloud_synced_at, stamp)
                    } else {
                        stringResource(status)
                    }
                    Text(
                        statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isError) zc.priorityUrgent else zc.textSecondary
                    )
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(zc.surface)
                    .hairlineBorder(shape = ZeroCardShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccountActionRow(
                    label = stringResource(R.string.cloud_sync),
                    enabled = !busy,
                    background = zc.accentSubtle,
                    borderColor = zc.accent,
                    textColor = zc.accent
                ) { run(R.string.cloud_synced) { account.sync() } }
                if (status == R.string.cloud_conflict || status == R.string.cloud_scope_error) {
                    AccountActionRow(
                        label = stringResource(R.string.cloud_resolve),
                        enabled = !busy,
                        background = zc.background,
                        borderColor = zc.priorityUrgent,
                        textColor = zc.priorityUrgent
                    ) { confirm = R.string.cloud_resolve }
                }
                AccountActionRow(
                    label = stringResource(R.string.cloud_edit_nickname),
                    enabled = !busy,
                    background = zc.background,
                    borderColor = zc.hairlineBorder,
                    textColor = zc.textPrimary
                ) {
                    nicknameDraft = identity.nickname.orEmpty()
                    nicknameError = 0
                    editingNickname = true
                }
                AccountActionRow(
                    label = stringResource(R.string.cloud_copy_guest),
                    enabled = !busy,
                    background = zc.background,
                    borderColor = zc.hairlineBorder,
                    textColor = zc.textPrimary
                ) { confirm = R.string.cloud_copy_guest }
                AccountActionRow(
                    label = stringResource(R.string.cloud_logout),
                    enabled = !busy,
                    background = zc.background,
                    borderColor = zc.hairlineBorder,
                    textColor = zc.priorityUrgent
                ) { vm.signOut(beforeSwitch) }
                AccountActionRow(
                    label = stringResource(R.string.cloud_delete_account),
                    enabled = !busy,
                    background = zc.background,
                    borderColor = zc.priorityUrgent,
                    textColor = zc.priorityUrgent
                ) { confirm = R.string.cloud_delete_account }
            }
            Column(
                modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(zc.surface)
                    .hairlineBorder(shape = ZeroCardShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(stringResource(R.string.ics_feed_title), style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                Text(stringResource(R.string.ics_feed_desc), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                feedUrl?.let { urlPreview ->
                    Text(urlPreview, style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                }
                if (feedStatusRes != 0) {
                    Text(stringResource(feedStatusRes), style = MaterialTheme.typography.bodySmall, color = zc.accent)
                }
                fun fetchAndCopyFeed(rotate: Boolean) {
                    run(0) {
                        val token = account.getOrRotateCalendarFeed(rotate)
                        val url = "https://zero2do.vercel.app/api/calendar-feed?token=$token"
                        feedUrl = url
                        feedStatusRes = if (rotate) R.string.ics_feed_rotated else R.string.ics_feed_copied
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("ZERO ICS Feed", url))
                    }
                }
                AccountActionRow(
                    label = stringResource(R.string.ics_feed_copy),
                    enabled = !busy,
                    background = zc.accentSubtle,
                    borderColor = zc.accent,
                    textColor = zc.accent
                ) { fetchAndCopyFeed(rotate = false) }
                AccountActionRow(
                    label = stringResource(R.string.ics_feed_rotate),
                    enabled = !busy,
                    background = zc.background,
                    borderColor = zc.hairlineBorder,
                    textColor = zc.priorityUrgent
                ) { fetchAndCopyFeed(rotate = true) }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(zc.surface)
                    .hairlineBorder(shape = ZeroCardShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(stringResource(R.string.cloud_offline_mode_title), style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                Text(stringResource(R.string.cloud_offline_mode_hint), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
            }
            Column(
                modifier = Modifier.fillMaxWidth().clip(ZeroCardShape).background(zc.surface)
                    .hairlineBorder(shape = ZeroCardShape).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccountActionRow(
                    label = stringResource(R.string.cloud_login),
                    enabled = !busy,
                    background = zc.accentSubtle,
                    borderColor = zc.accent,
                    textColor = zc.accent
                ) { run(0) { beforeSwitch(); account.exitOfflineMode() } }
            }
        }
    }
    if (editingNickname) {
        val trimmed = nicknameDraft.trim()
        val valid = trimmed.codePointCount(0, trimmed.length) in 1..32 && trimmed.none { it == '@' || it.isISOControl() }
        AlertDialog(
            onDismissRequest = { if (!busy) editingNickname = false },
            title = { Text(stringResource(R.string.cloud_edit_nickname)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.cloud_name_hint), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                    OutlinedTextField(
                        value = nicknameDraft,
                        onValueChange = { nicknameDraft = it; nicknameError = 0 },
                        label = { Text(stringResource(R.string.cloud_nickname)) },
                        singleLine = true,
                        enabled = !busy,
                        shape = ZeroSmallShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (nicknameError != 0) {
                        Text(stringResource(nicknameError), style = MaterialTheme.typography.bodySmall, color = zc.priorityUrgent)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (!valid) {
                            nicknameError = R.string.cloud_nickname_invalid
                            return@TextButton
                        }
                        if (busy) return@TextButton
                        busy = true
                        nicknameError = 0
                        scope.launch {
                            try {
                                account.updateNickname(trimmed)
                                vm.status.value = R.string.cloud_nickname_updated
                                editingNickname = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                nicknameError = accountError(failure)
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text(stringResource(R.string.action_apply), color = zc.accent) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { editingNickname = false }) {
                    Text(stringResource(R.string.action_cancel), color = zc.textSecondary)
                }
            }
        )
    }
    if (confirm != 0) {
        val reset = confirm == R.string.cloud_resolve
        val deleting = confirm == R.string.cloud_delete_account
        AlertDialog(
            onDismissRequest = { confirm = 0 },
            title = { Text(stringResource(confirm)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when {
                            deleting -> stringResource(R.string.cloud_delete_account_hint, identity.email.orEmpty())
                            reset -> stringResource(R.string.cloud_resolve_hint)
                            else -> stringResource(R.string.cloud_copy_hint)
                        }
                    )
                    if (reset && localCounts != null) {
                        val (tasksCount, foldersCount) = localCounts!!
                        Text(
                            stringResource(R.string.cloud_conflict_local_summary, tasksCount, foldersCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = zc.textSecondary
                        )
                    }
                    if (reset && onExportLocalBackup != null) {
                        TextButton(onClick = {
                            confirm = 0
                            onExportLocalBackup()
                        }) {
                            Text(stringResource(R.string.cloud_export_before_resolve), color = zc.accent)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = 0
                    when {
                        deleting -> run(0) { beforeSwitch(); account.deleteAccount() }
                        reset -> run(R.string.cloud_synced) { account.sync(true) }
                        else -> run(R.string.cloud_synced) { account.copyGuest() }
                    }
                }) {
                    Text(
                        stringResource(if (deleting) R.string.cloud_delete_account else R.string.action_apply),
                        color = if (reset || deleting) zc.priorityUrgent else zc.accent
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = 0 }) { Text(stringResource(R.string.action_cancel), color = zc.textSecondary) }
            }
        )
    }
}

@Composable
private fun AccountActionRow(
    label: String,
    enabled: Boolean,
    background: Color,
    borderColor: Color,
    textColor: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(ZeroSmallShape)
            .background(background)
            .hairlineBorder(shape = ZeroSmallShape, color = borderColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) textColor else textColor.copy(alpha = 0.5f)
        )
    }
}

@Composable
fun InvitationInbox(vm: AccountViewModel = hiltViewModel()) {
    val zc = ZeroTheme.colors
    val invitations by vm.account.invitations.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    if (invitations.isEmpty()) {
        LaunchedEffect(Unit) { open = false }
        return
    }
    AccountActionRow(
        label = stringResource(R.string.cloud_inbox_count, invitations.size),
        enabled = true,
        background = zc.accentSubtle,
        borderColor = zc.accent,
        textColor = zc.accent
    ) { error = 0; open = true }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.cloud_inbox)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (invitation in invitations) {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(ZeroSmallShape).background(zc.surfaceElevated)
                            .hairlineBorder(shape = ZeroSmallShape).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(invitation.title, style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                        Text(stringResource(R.string.cloud_invited_by, invitation.sender),
                            style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                        Button(
                            enabled = !busy,
                            shape = ZeroSmallShape,
                            colors = ButtonDefaults.buttonColors(containerColor = zc.accent, contentColor = zc.onAccent),
                            onClick = {
                                if (busy) return@Button
                                busy = true
                                error = 0
                                scope.launch {
                                    try { vm.account.join(invitation.token) }
                                    catch (cancelled: CancellationException) { throw cancelled }
                                    catch (failure: Exception) { error = accountError(failure) }
                                    finally { busy = false }
                                }
                            }
                        ) { Text(stringResource(R.string.cloud_accept)) }
                    }
                }
                if (error != 0) Text(stringResource(error), style = MaterialTheme.typography.bodySmall, color = zc.priorityUrgent)
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_close), color = zc.textSecondary) } }
    )
}
