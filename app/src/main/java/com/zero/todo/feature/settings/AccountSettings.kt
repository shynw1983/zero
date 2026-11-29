package com.zero.todo.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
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
import com.zero.todo.data.cloud.CloudAccountRepository
import com.zero.todo.domain.model.TaskItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AccountViewModel @Inject constructor(val account: CloudAccountRepository) : ViewModel() {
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
    else -> R.string.cloud_service_error
}

@Composable
fun ForegroundAccountSync(onWorkspaceChanged: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    val owner = LocalLifecycleOwner.current
    val changes by vm.account.workspaceChanges.collectAsStateWithLifecycle()
    LaunchedEffect(changes) { if(changes>0)onWorkspaceChanged() }
    val identity by vm.account.identity.collectAsStateWithLifecycle()
    LaunchedEffect(owner,identity.email) {
        if(identity.nickname!=null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(true) {
                vm.runAction(R.string.cloud_synced) { vm.account.sync() }
                delay(15000)
            }
        }
    }
}

@Composable
fun AccountSettings(beforeSwitch: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    if(BuildConfig.SUPABASE_URL.isEmpty()) { Text(stringResource(R.string.cloud_unconfigured)); return }
    val account = vm.account
    val status by vm.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    fun run(result: Int, block: suspend () -> Unit) {
        if(busy)return
        busy=true
        scope.launch { try { vm.runAction(result,block) } finally { busy=false } }
    }
    val identity by account.identity.collectAsStateWithLifecycle()
    var confirm by remember { mutableIntStateOf(0) }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if (identity.email != null) {
            Text(identity.nickname.orEmpty(), style = MaterialTheme.typography.titleLarge)
            Text(identity.email.orEmpty())
            InvitationInbox(vm)
            Button(onClick={run(R.string.cloud_synced) { account.sync() }},enabled=!busy) { Text(stringResource(R.string.cloud_sync)) }
            if(status==R.string.cloud_conflict || status==R.string.cloud_scope_error)TextButton(onClick={confirm=R.string.cloud_resolve},enabled=!busy) { Text(stringResource(R.string.cloud_resolve)) }
            TextButton(onClick={confirm=R.string.cloud_copy_guest},enabled=!busy) { Text(stringResource(R.string.cloud_copy_guest)) }
            TextButton(onClick={vm.signOut(beforeSwitch)},enabled=!busy) { Text(stringResource(R.string.cloud_logout)) }
        }
        if(status!=0)Text(stringResource(status))
    }
    if(confirm!=0) {
        val reset=confirm==R.string.cloud_resolve
        AlertDialog(onDismissRequest={confirm=0},title={Text(stringResource(confirm))},
            text={Text(stringResource(if(reset) R.string.cloud_resolve_hint else R.string.cloud_copy_hint))},
            confirmButton={TextButton(onClick={confirm=0;run(R.string.cloud_synced){if(reset)account.sync(true) else account.copyGuest()}}){Text(stringResource(R.string.action_apply))}},
            dismissButton={TextButton(onClick={confirm=0}){Text(stringResource(R.string.action_cancel))}})
    }
}

@Composable
fun InvitationInbox(vm: AccountViewModel = hiltViewModel()) {
    val invitations by vm.account.invitations.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    if (invitations.isEmpty()) {
        LaunchedEffect(Unit) { open = false }
        return
    }
    TextButton(onClick = { error = 0; open = true }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.cloud_inbox_count, invitations.size))
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.cloud_inbox)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (invitation in invitations) {
                    Text(invitation.title, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.cloud_invited_by, invitation.sender))
                    Button(enabled = !busy, onClick = {
                        if (busy) return@Button
                        busy = true
                        error = 0
                        scope.launch {
                            try { vm.account.join(invitation.token) }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (failure: Exception) { error = accountError(failure) }
                            finally { busy = false }
                        }
                    }) { Text(stringResource(R.string.cloud_accept)) }
                }
                if (error != 0) Text(stringResource(error))
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_close)) } }
    )
}

@Composable
fun TaskShareDialog(
    task: TaskItem,
    onDismiss: () -> Unit,
    vm: AccountViewModel = hiltViewModel()
) {
    val identity by vm.account.identity.collectAsStateWithLifecycle()
    val current = identity.email
    val scope = rememberCoroutineScope()
    var recipient by rememberSaveable(task.id, current) { mutableStateOf("") }
    var result by remember(task.id, current) { mutableIntStateOf(0) }
    var busy by remember(task.id, current) { mutableStateOf(false) }
    var error by remember(task.id, current) { mutableIntStateOf(0) }
    var person by remember(task.id, current) { mutableStateOf<com.zero.todo.data.cloud.RecipientProfile?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cloud_share_task)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(task.title, style = MaterialTheme.typography.titleMedium)
                when {
                    BuildConfig.SUPABASE_URL.isEmpty() -> Text(stringResource(R.string.cloud_unconfigured))
                    else -> {
                        Text(stringResource(R.string.cloud_share_hint))
                        OutlinedTextField(
                            value = recipient,
                            onValueChange = { recipient = it; person = null; result = 0; error = 0 },
                            label = { Text(stringResource(R.string.cloud_recipient)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                            singleLine = true,
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        )
                        person?.let { Text(it.nickname, style = MaterialTheme.typography.titleMedium) }
                        if (result == 0) {
                            Button(enabled = !busy && recipient.isNotBlank(), onClick = {
                                if (busy) return@Button
                                busy = true
                                error = 0
                                scope.launch {
                                    try {
                                        val selected = person
                                        if (selected == null) person = vm.account.findRecipient(recipient)
                                        else result = if (vm.account.sendInvitation(task.id, selected.id)) R.string.cloud_invite_sent else R.string.cloud_already_joined
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        error = if (failure.message == "cloud_scope_error") R.string.cloud_invite_scope else accountError(failure)
                                    } finally {
                                        busy = false
                                    }
                                }
                            }) { Text(stringResource(if (person == null) R.string.cloud_find else R.string.cloud_invite)) }
                        } else {
                            Text(stringResource(result, person?.nickname.orEmpty()))
                        }
                        if (error != 0) Text(stringResource(error))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}
