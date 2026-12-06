package com.zero.todo.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.data.cloud.RecipientProfile
import com.zero.todo.data.cloud.SharingEntry
import com.zero.todo.data.cloud.TaskSharing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ManageTaskSharing(taskId: String, title: String, @StringRes heading: Int, onDismiss: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    val zc = ZeroTheme.colors
    val identity by vm.account.identity.collectAsStateWithLifecycle()
    if (identity.email == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(heading)) },
            text = { Text(stringResource(R.string.cloud_offline_share_hint), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close), color = zc.textSecondary) } }
        )
        return
    }
    var source by rememberSaveable(taskId) { mutableStateOf(taskId) }
    var sourceTitle by rememberSaveable(taskId) { mutableStateOf(title) }
    var inviting by rememberSaveable(source) { mutableStateOf(false) }
    var refresh by remember(source) { mutableIntStateOf(0) }
    var details by remember(source) { mutableStateOf<TaskSharing?>(null) }
    var feedback by remember(source) { mutableStateOf<Pair<Int, String>?>(null) }
    var selected by remember(source) { mutableStateOf<SharingEntry?>(null) }
    var confirmLeave by remember(source) { mutableStateOf(false) }
    var error by remember(source) { mutableIntStateOf(0) }
    var busy by remember(source) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(source, refresh) {
        busy = true
        error = 0
        try { details = vm.account.sharing(source) }
        catch (cancel: CancellationException) { throw cancel }
        catch (failure: Exception) {
            details = null
            error = accountError(failure).takeUnless { it == R.string.cloud_service_error } ?: R.string.cloud_load_sharing_error
        }
        finally { busy = false }
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmLeave = false },
            title = { Text(stringResource(R.string.cloud_leave_sharing)) },
            text = { Text(stringResource(R.string.cloud_leave_prompt, sourceTitle)) },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { confirmLeave = false }) {
                    Text(stringResource(R.string.action_cancel), color = zc.textSecondary)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (busy) return@TextButton
                    busy = true
                    confirmLeave = false
                    error = 0
                    scope.launch {
                        try {
                            vm.account.leaveSharing(source)
                            onDismiss()
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (failure: Exception) {
                            error = accountError(failure)
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(stringResource(R.string.cloud_leave_sharing), color = zc.priorityUrgent) }
            }
        )
        return
    }
    val entry = selected
    if (entry != null) {
        val label = if (entry.pending) R.string.cloud_retract else R.string.cloud_remove
        AlertDialog(onDismissRequest = { selected = null }, title = { Text(stringResource(label)) },
            text = { Text(stringResource(if (entry.pending) R.string.cloud_retract_prompt else R.string.cloud_remove_prompt, entry.name, sourceTitle)) },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(stringResource(R.string.action_cancel), color = zc.textSecondary) } },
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
                }) { Text(stringResource(label), color = zc.priorityUrgent) }
            })
        return
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(if (source == taskId) heading else R.string.cloud_manage)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(sourceTitle, style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = zc.accent, trackColor = zc.surfaceElevated)
                val access = details
                if (access != null) {
                    Text(stringResource(R.string.cloud_members), style = MaterialTheme.typography.labelLarge, color = zc.textSecondary)
                    SharingPerson(access.owner, stringResource(R.string.cloud_owner))
                    if (!access.canManage) {
                        Text(stringResource(R.string.cloud_my_access), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
                        OutlinedButton(
                            enabled = !busy,
                            shape = ZeroSmallShape,
                            modifier = Modifier.heightIn(min = 44.dp),
                            border = BorderStroke(ZeroDimens.HairlineWidth, zc.priorityUrgent),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = zc.priorityUrgent),
                            onClick = { confirmLeave = true }
                        ) {
                            Text(stringResource(R.string.cloud_leave_sharing))
                        }
                    } else {
                        listOf(false, true).forEach { pending ->
                            val entries = access.entries.filter { it.pending == pending }
                            if (pending && entries.isNotEmpty()) {
                                Text(stringResource(R.string.cloud_pending), style = MaterialTheme.typography.labelLarge, color = zc.textSecondary)
                            }
                            entries.forEach { person ->
                                HorizontalDivider(thickness = 0.5.dp, color = zc.hairlineBorder)
                                val direct = source == person.source
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        SharingPerson(person.name, when {
                                            !direct -> stringResource(R.string.cloud_inherited, person.sourceTitle)
                                            pending -> stringResource(if (person.role == "viewer") R.string.cloud_viewer else R.string.cloud_editor)
                                            else -> stringResource(if (person.role == "viewer") R.string.cloud_viewer else R.string.cloud_editor)
                                        })
                                    }
                                    if (direct && !pending) {
                                        TextButton(
                                            enabled = !busy,
                                            modifier = Modifier.heightIn(min = 44.dp),
                                            onClick = {
                                                val nextRole = if (person.role == "viewer") "editor" else "viewer"
                                                busy = true
                                                error = 0
                                                scope.launch {
                                                    try { details = vm.account.updateMemberRole(source, person.handle, nextRole) }
                                                    catch (cancel: CancellationException) { throw cancel }
                                                    catch (failure: Exception) { error = accountError(failure) }
                                                    finally { busy = false }
                                                }
                                            }
                                        ) {
                                            Text(stringResource(if (person.role == "viewer") R.string.cloud_editor else R.string.cloud_viewer), color = zc.accent)
                                        }
                                    }
                                    TextButton(
                                        enabled = !busy,
                                        modifier = Modifier.heightIn(min = 44.dp),
                                        onClick = {
                                            if (direct) selected = person
                                            else { source = person.source; sourceTitle = person.sourceTitle }
                                        }
                                    ) {
                                        Text(
                                            stringResource(when {
                                                !direct -> R.string.cloud_at_source
                                                pending -> R.string.cloud_retract
                                                else -> R.string.cloud_remove
                                            }),
                                            color = if (direct) zc.priorityUrgent else zc.accent
                                        )
                                    }
                                }
                            }
                        }
                        if (inviting) {
                            key(source) {
                                TaskInviteForm(source, access.entries, vm, onResult = { message, nickname ->
                                    feedback = message to nickname
                                    inviting = false
                                    refresh++
                                })
                            }
                        } else {
                            OutlinedButton(
                                enabled = !busy,
                                shape = ZeroSmallShape,
                                modifier = Modifier.heightIn(min = 44.dp),
                                border = BorderStroke(ZeroDimens.HairlineWidth, zc.accent),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = zc.accent),
                                onClick = { feedback = null; inviting = true }
                            ) {
                                Text(stringResource(R.string.cloud_add_person))
                            }
                        }
                    }
                }
                feedback?.let { (message, nickname) ->
                    Text(stringResource(message, nickname), style = MaterialTheme.typography.bodySmall, color = zc.accent)
                }
                if (error != 0) {
                    Text(stringResource(error), style = MaterialTheme.typography.bodySmall, color = zc.priorityUrgent)
                }
                TextButton(
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 44.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = zc.textSecondary),
                    onClick = { refresh++ }
                ) { Text(stringResource(R.string.cloud_refresh_access)) }
            }
        },
        dismissButton = { if (source != taskId) TextButton(enabled = !busy,onClick = { source = taskId; sourceTitle = title }) {
            Text(stringResource(R.string.cd_back_to_list), color = zc.textSecondary)
        } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close), color = zc.textSecondary) } })
}

@Composable
private fun SharingPerson(name: String, role: String?) {
    val zc = ZeroTheme.colors
    Text(name, style = MaterialTheme.typography.bodyLarge, color = zc.textPrimary)
    role?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = zc.textSecondary) }
}

@Composable
private fun TaskInviteForm(
    taskId: String,
    entries: List<SharingEntry>,
    vm: AccountViewModel,
    onResult: (Int, String) -> Unit
) {
    val zc = ZeroTheme.colors
    val scope = rememberCoroutineScope()
    var recipient by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf("editor") }
    var person by remember { mutableStateOf<RecipientProfile?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val selected = person
    val existing = selected?.let { profile -> entries.find { it.source == taskId && it.name == profile.nickname } }

    Text(stringResource(R.string.cloud_share_hint), style = MaterialTheme.typography.bodySmall, color = zc.textSecondary)
    OutlinedTextField(
        value = recipient,
        onValueChange = { recipient = it; person = null; error = 0 },
        label = { Text(stringResource(R.string.cloud_recipient)) },
        singleLine = true,
        enabled = !busy,
        shape = ZeroSmallShape,
        modifier = Modifier.fillMaxWidth()
    )
    if (existing != null) {
        Text(
            stringResource(if (existing.pending) R.string.cloud_already_invited else R.string.cloud_already_joined, existing.name),
            style = MaterialTheme.typography.bodySmall,
            color = zc.textSecondary
        )
    } else {
        selected?.let {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(ZeroSmallShape).background(zc.surfaceElevated)
                        .hairlineBorder(shape = ZeroSmallShape).padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(it.nickname, style = MaterialTheme.typography.titleMedium, color = zc.textPrimary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("editor" to R.string.cloud_editor, "viewer" to R.string.cloud_viewer).forEach { (rKey, labelRes) ->
                        FilterChip(
                            selected = role == rKey,
                            onClick = { role = rKey },
                            label = { Text(stringResource(labelRes)) }
                        )
                    }
                }
            }
        }
        Button(
            enabled = !busy && recipient.isNotBlank(),
            shape = ZeroSmallShape,
            modifier = Modifier.heightIn(min = 44.dp),
            colors = ButtonDefaults.buttonColors(containerColor = zc.accent, contentColor = zc.onAccent),
            onClick = {
                if (busy) return@Button
                busy = true
                error = 0
                scope.launch {
                    try {
                        if (selected == null) {
                            person = vm.account.findRecipient(recipient)
                        } else {
                            val sent = vm.account.sendInvitation(taskId, selected.id, role)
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
            }
        ) { Text(stringResource(if (selected == null) R.string.cloud_find else R.string.cloud_invite)) }
    }
    if (error != 0) Text(stringResource(error), style = MaterialTheme.typography.bodySmall, color = zc.priorityUrgent)
}
