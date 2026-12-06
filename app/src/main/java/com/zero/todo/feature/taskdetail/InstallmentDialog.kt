package com.zero.todo.feature.taskdetail

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.InstallmentRule
import com.zero.todo.core.common.InstallmentTitle
import com.zero.todo.core.common.SavedInstallmentRule
import com.zero.todo.domain.model.TaskItem
import org.json.JSONArray
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal class InstallmentPreferences(context: Context, account: String, task: TaskItem) {
    private val prefs = context.getSharedPreferences("installment_rules", Context.MODE_PRIVATE)
    private val scope = JSONArray(listOf(account, task.parentTaskId, if (task.parentTaskId == null) task.folderId else null)).toString()

    fun read(): List<SavedInstallmentRule> = prefs.getStringSet(scope, emptySet()).orEmpty().mapNotNull {
        runCatching {
            val row = JSONArray(it)
            SavedInstallmentRule(row.getString(0), InstallmentRule(row.getInt(1), row.getInt(2), row.getInt(3)))
        }.getOrNull()
    }

    fun save(title: InstallmentTitle, rule: InstallmentRule) {
        val rows = read().filter { it.template != title.template(it.rule) } +
            SavedInstallmentRule(requireNotNull(title.template(rule)), rule)
        val entries = rows.map { JSONArray(listOf(it.template, it.rule.year, it.rule.period, it.rule.total)).toString() }
        prefs.edit().putStringSet(scope, entries.toSet()).apply()
    }
}

@Composable
internal fun InstallmentMenuLabel(task: TaskItem, title: InstallmentTitle, account: String) {
    val context = LocalContext.current
    val next = remember(task, account) {
        val rule = title.suggest(InstallmentPreferences(context, account, task).read())
        title.preview(rule)?.next
    }
    Text(if (next == null) stringResource(R.string.installment_next) else stringResource(R.string.installment_menu_preview, next))
}

@Composable
internal fun InstallmentDialog(
    task: TaskItem, title: InstallmentTitle, account: String, tasks: List<TaskItem>,
    onConfirm: (InstallmentRule) -> Unit, onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val prefs = remember(task, account) { InstallmentPreferences(context, account, task) }
    val saved = remember(prefs) { prefs.read() }
    val initial = remember(saved, title) { title.suggest(saved) }
    var year by rememberSaveable(task.id) { mutableIntStateOf(initial.year) }
    var period by rememberSaveable(task.id) { mutableIntStateOf(initial.period) }
    var count by rememberSaveable(task.id) { mutableStateOf(initial.total.takeIf { it > 0 }?.toString().orEmpty()) }
    var editFields by rememberSaveable(task.id) { mutableStateOf(initial.period < 0) }
    val explicit = title.explicitTotal(period)
    val rule = InstallmentRule(year, period, explicit ?: count.toIntOrNull() ?: 0)
    val preview = title.preview(rule)
    val peers = remember(tasks, task.parentTaskId, task.folderId) {
        tasks.filter { !it.isDeleted && it.parentTaskId == task.parentTaskId && (task.parentTaskId != null || it.folderId == task.folderId) }
    }
    fun match(name: String?) = name?.let { target ->
        val key = InstallmentTitle(target).comparableOccurrence(rule)
        peers.firstOrNull { InstallmentTitle(it.title).comparableOccurrence(rule) == key }
    }
    val existing = remember(peers, rule, preview) { match(preview?.next) }
    val history = remember(peers, rule, preview) { match(preview?.previousYear)?.dueDate }
    val explainFraction = explicit != null && !title.isPeriod(period) && saved.none { it.rule == rule && it.template == title.template(rule) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.installment_next)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(task.title)
                if (editFields) {
                    NumberChoice(R.string.installment_year, R.string.installment_no_year, title.labels, year) { year = it }
                    NumberChoice(R.string.installment_period, R.string.installment_choose, title.labels, period) { period = it }
                } else {
                    TextButton(onClick = { editFields = true }) { Text(stringResource(R.string.installment_fields)) }
                }
                OutlinedTextField(value = explicit?.toString() ?: count,
                    onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) count = it },
                    readOnly = explicit != null, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.installment_total)) },
                    modifier = Modifier.fillMaxWidth())
                Text(stringResource(if (explainFraction) R.string.installment_fraction else R.string.installment_hint))
                if (preview != null) Text(preview.next, style = MaterialTheme.typography.titleMedium)
                else if (count.isNotEmpty() || explicit != null) Text(stringResource(R.string.installment_check))
                if (history != null) {
                    val date = Instant.ofEpochMilli(history).atZone(ZoneId.systemDefault()).toLocalDate()
                    Text(stringResource(R.string.installment_history, date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = preview != null, onClick = { prefs.save(title, rule); onConfirm(rule) }) {
                Text(stringResource(if (existing != null) R.string.installment_open else R.string.installment_create))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun NumberChoice(label: Int, none: Int, labels: List<String>, selected: Int, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)) {
            Text(stringResource(label) + " · " + (labels.getOrNull(selected) ?: stringResource(none)))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(stringResource(none)) + labels).forEachIndexed { i, text ->
                DropdownMenuItem(text = { Text(text) }, onClick = { choose(i - 1); open = false })
            }
        }
    }
}
