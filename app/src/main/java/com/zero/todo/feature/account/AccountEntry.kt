package com.zero.todo.feature.account

import android.app.Activity
import android.util.Patterns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.feature.settings.AccountViewModel
import com.zero.todo.feature.settings.accountError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun AccountEntry(vm: AccountViewModel = hiltViewModel(), workspace: @Composable () -> Unit) {
    val account = vm.account
    val identity by account.identity.collectAsStateWithLifecycle()
    var error by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun run(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = 0
        scope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (failure: Exception) {
                error = accountError(failure).takeUnless { it == R.string.cloud_service_error } ?: R.string.cloud_entry_error
            } finally { busy = false }
        }
    }
    LaunchedEffect(account) {
        account.load()
        val restored = account.identity.value
        if (restored.email != null && restored.nickname == null) run { account.restoreProfile() }
    }
    if (identity.loaded && identity.nickname != null) {
        key(identity.email) { workspace() }
        return
    }
    val dark = isSystemInDarkTheme()
    val activity = LocalView.current.context as? Activity ?: LocalContext.current as? Activity
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    ZeroTheme(darkTheme = dark) {
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().imePadding(),
            contentAlignment = Alignment.Center) {
            if (!identity.loaded) { CircularProgressIndicator(); return@Box }
            var registering by rememberSaveable { mutableStateOf(false) }
            var email by rememberSaveable { mutableStateOf("") }
            var nickname by rememberSaveable { mutableStateOf("") }
            var sent by rememberSaveable { mutableStateOf(false) }
            var code by remember { mutableStateOf("") }
            val needsName = identity.email != null
            val validName = nickname.trim().let { it.codePointCount(0,it.length) in 1..32 && it.none { c -> c == '@' || c.isISOControl() } }
            Column(Modifier.widthIn(max = 452.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Image(painterResource(R.drawable.ic_launcher_foreground), null,
                        Modifier.size(44.dp).clip(RoundedCornerShape(11.dp)).background(Color(0xff09090b)))
                    Text(stringResource(R.string.app_name), fontSize = 18.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(thickness = 0.5.dp)
                val title = when { needsName -> R.string.cloud_choose_name; sent -> R.string.cloud_verify_title
                    registering -> R.string.cloud_new; else -> R.string.cloud_welcome }
                Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text(when {
                    needsName -> identity.email.orEmpty() + "\n" + stringResource(R.string.cloud_name_hint)
                    sent -> stringResource(R.string.cloud_code_destination, email.trim())
                    registering -> stringResource(R.string.cloud_name_hint)
                    else -> stringResource(R.string.cloud_entry_hint)
                }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (!needsName && !sent) {
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surfaceVariant).padding(3.dp)) {
                        listOf(false, true).forEach { create ->
                            val selected = registering == create
                            TextButton(onClick = { registering = create; error = 0 }, enabled = !busy,
                                modifier = Modifier.weight(1f).heightIn(min = 44.dp), shape = MaterialTheme.shapes.small,
                                colors = ButtonDefaults.textButtonColors(containerColor = if (selected) colors.surface else Color.Transparent)) {
                                Text(stringResource(if (create) R.string.cloud_register else R.string.cloud_login))
                            }
                        }
                    }
                    EntryField(R.string.cloud_email,email,{email=it},KeyboardType.Email,!busy)
                }
                if (needsName || registering && !sent) EntryField(R.string.cloud_nickname,nickname,{nickname=it},KeyboardType.Text,!busy)
                if (sent && !needsName) EntryField(R.string.cloud_code,code,{code=it.filter { c -> c in '0'..'9' }.take(6)},KeyboardType.Number,!busy)
                if (error != 0) Text(stringResource(error),color = colors.error)
                val eligible = when { needsName -> validName; sent -> code.length == 6
                    else -> Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() && (!registering || validName) }
                Button(enabled = !busy && eligible, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = MaterialTheme.shapes.medium, onClick = {
                        run {
                            when {
                                needsName -> account.registerProfile(nickname)
                                sent -> {
                                    account.verify(email,code)
                                    if (registering && account.identity.value.nickname == null) account.registerProfile(nickname)
                                }
                                else -> { account.send(email,registering); sent = true }
                            }
                        }
                    }) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(if (!needsName && !sent) R.string.cloud_send else R.string.cloud_continue))
                }
                if (sent && !needsName) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(enabled=!busy,onClick={ sent=false;code="";error=0 }) { Text(stringResource(R.string.cloud_change_email)) }
                    TextButton(enabled=!busy,onClick={ run { account.send(email,registering);code="";error=R.string.cloud_sent } }) { Text(stringResource(R.string.cloud_resend)) }
                }
                if (needsName) TextButton(enabled=!busy,onClick={ run { account.logout();sent=false;code="";nickname="" } }) { Text(stringResource(R.string.cloud_logout)) }
            }
        }
    }
}

@Composable
private fun EntryField(label: Int, value: String, change: (String) -> Unit, type: KeyboardType, enabled: Boolean) {
    OutlinedTextField(value = value, onValueChange = change, modifier = Modifier.fillMaxWidth(), singleLine = true,
        enabled = enabled, label = { Text(stringResource(label)) }, keyboardOptions = KeyboardOptions(keyboardType = type))
}
