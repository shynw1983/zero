package com.zero.todo.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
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
    suspend fun runAction(result: Int, action: suspend () -> Unit) {
        try {
            action()
            status.value = result
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            status.value = when(error.message) {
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
        }
    }
}

@Composable
fun ForegroundAccountSync(onWorkspaceChanged: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    val owner = LocalLifecycleOwner.current
    val changes by vm.account.workspaceChanges.collectAsStateWithLifecycle()
    LaunchedEffect(changes) { if(changes>0)onWorkspaceChanged() }
    val email by vm.account.email.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { vm.account.load() }
    LaunchedEffect(owner,email) {
        if(email!=null) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while(true) {
                vm.runAction(R.string.cloud_synced) { vm.account.sync() }
                delay(15000)
            }
        }
    }
}

@Composable
fun AccountSettings(tasks: List<TaskItem>, beforeSwitch: () -> Unit, vm: AccountViewModel = hiltViewModel()) {
    if(BuildConfig.SUPABASE_URL.isEmpty()) { Text(stringResource(R.string.cloud_unconfigured)); return }
    val account = vm.account
    val current by account.email.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    fun run(result: Int, block: suspend () -> Unit) {
        if(busy)return
        busy=true
        scope.launch { try { vm.runAction(result,block) } finally { busy=false } }
    }
    var email by rememberSaveable { mutableStateOf("") }
    var sentTo by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var recipient by rememberSaveable(current) { mutableStateOf("") }
    var selected by rememberSaveable(current) { mutableStateOf("") }
    var link by remember(current) { mutableStateOf("") }
    var incoming by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    val roots = tasks.filter { it.parentTaskId==null && !it.isDeleted }
    val project = roots.firstOrNull { it.id==selected } ?: roots.firstOrNull()
    LaunchedEffect(account) { account.load() }
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
        if(current==null) {
            Text(stringResource(R.string.cloud_intro))
            AccountField(R.string.cloud_email,email,{email=it},KeyboardType.Email)
            Button(onClick={run(R.string.cloud_sent) { sentTo=email.trim();code="";account.send(sentTo) }},enabled=!busy&&email.isNotBlank()) { Text(stringResource(R.string.cloud_send)) }
            if(sentTo.isNotEmpty() && email.trim()==sentTo) {
                AccountField(R.string.cloud_code,code,{code=it},KeyboardType.Number)
                Button(onClick={run(R.string.cloud_synced) { beforeSwitch();account.verify(sentTo,code);code="";account.sync() }},enabled=!busy&&code.matches(Regex("[0-9]{6}"))) { Text(stringResource(R.string.cloud_login)) }
            }
        } else {
            Text(current.orEmpty())
            Button(onClick={run(R.string.cloud_synced) { account.sync() }},enabled=!busy) { Text(stringResource(R.string.cloud_sync)) }
            if(status==R.string.cloud_conflict || status==R.string.cloud_scope_error)TextButton(onClick={confirm=R.string.cloud_resolve},enabled=!busy) { Text(stringResource(R.string.cloud_resolve)) }
            TextButton(onClick={confirm=R.string.cloud_copy_guest},enabled=!busy) { Text(stringResource(R.string.cloud_copy_guest)) }
            if(project!=null) {
                Text(stringResource(R.string.cloud_project))
                Box {
                    OutlinedButton(onClick={menu=true}) { Text(project.title) }
                    DropdownMenu(expanded=menu,onDismissRequest={menu=false}) {
                        roots.forEach { row-> DropdownMenuItem(text={Text(row.title)},onClick={selected=row.id;menu=false;link=""}) }
                    }
                }
                AccountField(R.string.cloud_recipient,recipient,{recipient=it;link=""},KeyboardType.Email)
                Text(stringResource(R.string.cloud_share_hint))
                Button(onClick={run(R.string.cloud_invite_link) { link=account.invite(project.id,recipient) }},enabled=!busy&&recipient.isNotBlank()) { Text(stringResource(R.string.cloud_invite)) }
                if(link.isNotEmpty()) {
                    val label=stringResource(R.string.cloud_invite_link)
                    TextButton(onClick={context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label,link))}) { Text(stringResource(R.string.cloud_copy_link)) }
                }
            }
            AccountField(R.string.cloud_invite_link,incoming,{incoming=it},KeyboardType.Uri)
            Button(onClick={run(R.string.cloud_joined) { account.join(incoming);incoming="" }},enabled=!busy&&incoming.isNotBlank()) { Text(stringResource(R.string.cloud_join)) }
            TextButton(onClick={run(0) { beforeSwitch();account.logout();sentTo="";email="" }},enabled=!busy) { Text(stringResource(R.string.cloud_logout)) }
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
private fun AccountField(label: Int, value: String, change: (String)->Unit, type: KeyboardType) {
    OutlinedTextField(value=value,onValueChange=change,modifier=Modifier.fillMaxWidth(),singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=type),label={Text(stringResource(label))})
}
