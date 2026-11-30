package com.zero.todo.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.annotation.StringRes
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zero.todo.R
import com.zero.todo.data.cloud.RecipientProfile
import com.zero.todo.data.cloud.SharingEntry
import com.zero.todo.data.cloud.TaskSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ManageTaskSharing(taskId: String, title: String, @StringRes heading: Int, onDismiss: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    var source by rememberSaveable(taskId) { mutableStateOf(taskId) }
    var sourceTitle by rememberSaveable(taskId) { mutableStateOf(title) }
    var inviting by rememberSaveable(source) { mutableStateOf(false) }
    var refresh by remember(source) { mutableIntStateOf(0) }
    var details by remember(source) { mutableStateOf<TaskSharing?>(null) }
    var feedback by remember(source) { mutableStateOf<Pair<Int, String>?>(null) }
    var selected by remember(source) { mutableStateOf<SharingEntry?>(null) }
    var error by remember(source) { mutableIntStateOf(0) }
    var busy by remember(source) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(source, refresh) {
        busy = true
        error = 0
        try { details = vm.account.sharing(source) }
        catch (cancel: CancellationException) { throw cancel }
        catch (failure: Exception) { details = null; error = R.string.cloud_load_sharing_error }
        finally { busy = false }
    }
    val entry = selected
    if (entry != null) {
        val label = if (entry.pending) R.string.cloud_retract else R.string.cloud_remove
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(stringResource(label)) },
            text = { Text(stringResource(if (entry.pending) R.string.cloud_retract_prompt else R.string.cloud_remove_prompt, entry.name, sourceTitle)) },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.action_cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    if (busy) return@TextButton
                    busy = true
                    selected = null
                    error = 0
                    feedback = null
                    scope.launch {
                        try { details = vm.account.removeAccess(source,entry) }
                        catch (cancel: CancellationException) { throw cancel }
                        catch (failure: Exception) { error = accountError(failure) }
                        finally { busy = false }
                    }
                }) { Text(stringResource(label), color = MaterialTheme.colorScheme.error) }
            })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(if (source == taskId) heading else R.string.cloud_manage)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sourceTitle, style = MaterialTheme.typography.titleMedium)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                val access = details
                if (access != null) {
                    Text(stringResource(R.string.cloud_members), style = MaterialTheme.typography.labelLarge)
                    SharingPerson(access.owner, stringResource(R.string.cloud_owner))
                    if (!access.canManage) Text(stringResource(R.string.cloud_my_access))
                    listOf(false,true).forEach { pending ->
                        val entries = access.entries.filter { it.pending == pending }
                        if (pending && entries.isNotEmpty()) Text(stringResource(R.string.cloud_pending), style = MaterialTheme.typography.labelLarge)
                        entries.forEach { person ->
                            HorizontalDivider(thickness = 0.5.dp)
                            val direct = source == person.source
                            SharingPerson(person.name, when {
                                !direct -> stringResource(R.string.cloud_inherited, person.sourceTitle)
                                pending -> null
                                else -> stringResource(R.string.cloud_editor)
                            })
                            TextButton(enabled = !busy, onClick = {
                                if (direct) selected = person
                                else { source = person.source; sourceTitle = person.sourceTitle }
                            }) { Text(stringResource(when {
                                !direct -> R.string.cloud_at_source
                                pending -> R.string.cloud_retract
                                else -> R.string.cloud_remove
                            })) }
                        }
                    }
                    if (access.canManage) {
                        if (inviting) {
                            key(source) {
                                TaskInviteForm(source, access.entries, vm, onResult = { message, nickname ->
                                    feedback = message to nickname
                                    inviting = false
                                    refresh++
                                })
                            }
                        } else {
                            OutlinedButton(enabled = !busy, onClick = { feedback = null; inviting = true }) {
                                Text(stringResource(R.string.cloud_add_person))
                            }
                        }
                    }
                }
                feedback?.let { (message, nickname) -> Text(stringResource(message, nickname)) }
                if (error != 0) Text(stringResource(error))
                TextButton(enabled = !busy, onClick = { refresh++ }) { Text(stringResource(R.string.cloud_refresh_access)) }
            }
        },
        dismissButton = { if (source != taskId) TextButton(enabled = !busy,onClick = { source = taskId; sourceTitle = title }) {
            Text(stringResource(R.string.cd_back_to_list))
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } })
}

@Composable
private fun SharingPerson(name: String, role: String?) {
    Text(name, style = MaterialTheme.typography.bodyLarge)
    role?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun TaskInviteForm(
    taskId: String,
    entries: List<SharingEntry>,
    vm: AccountViewModel,
    onResult: (Int, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var recipient by rememberSaveable { mutableStateOf("") }
    var person by remember { mutableStateOf<RecipientProfile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val selected = person
    val existing = selected?.let { profile -> entries.find { it.source == taskId && it.name == profile.nickname } }

    Text(stringResource(R.string.cloud_share_hint))
    OutlinedTextField(
        value = recipient,
        onValueChange = { recipient = it; person = null; error = 0 },
        label = { Text(stringResource(R.string.cloud_recipient)) },
        singleLine = true,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth()
    )
    if (existing != null) {
        Text(stringResource(if (existing.pending) R.string.cloud_already_invited else R.string.cloud_already_joined, existing.name))
    } else {
        selected?.let { Text(it.nickname, style = MaterialTheme.typography.titleMedium) }
        Button(enabled = !busy && recipient.isNotBlank(), onClick = {
            if (busy) return@Button
            busy = true
            error = 0
            scope.launch {
                try {
                    if (selected == null) {
                        person = vm.account.findRecipient(recipient)
                    } else {
                        val sent = vm.account.sendInvitation(taskId, selected.id)
                        onResult(if (sent) R.string.cloud_invite_sent else R.string.cloud_already_joined, selected.nickname)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    error = if (failure.message == "cloud_scope_error") R.string.cloud_invite_scope else accountError(failure)
                } finally {
                    busy = false
                }
            }
        }) { Text(stringResource(if (selected == null) R.string.cloud_find else R.string.cloud_invite)) }
    }
    if (error != 0) Text(stringResource(error))
}
