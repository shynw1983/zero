package com.zero.todo.feature.taskdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.designsystem.rememberZeroHaptics

@Composable
internal fun TaskChecklistSection(
    taskId: String,
    items: List<MarkdownChecklistItem>,
    onAdd: (String) -> Unit,
    onToggle: (Int) -> Unit,
    onRename: (Int, String) -> Unit,
    onRemove: (Int) -> Unit,
    onOpenLink: (String) -> Unit,
    taskTitle: String = "",
    onMove: (Int, Int) -> Unit = { _, _ -> },
    onReuse: (String) -> Unit = {}
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    var draft by rememberSaveable(taskId) { mutableStateOf("") }
    var editingLine by rememberSaveable(taskId) { mutableStateOf<Int?>(null) }

    var manage by remember { mutableStateOf(false) }
    var hideDone by rememberSaveable(taskId) { mutableStateOf(false) }
    var reuse by rememberSaveable(taskId) { mutableStateOf(false) }
    var batchAdd by rememberSaveable(taskId) { mutableStateOf(false) }
    var quantityLine by rememberSaveable(taskId) { mutableStateOf<Int?>(null) }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val visible = if (hideDone) items.filterNot { it.checked } else items

    fun add() {
        if (draft.isBlank()) return
        onAdd(draft)
        draft = ""
        haptics.reorderTick()
    }

    TaskDetailSection(stringResource(R.string.detail_checklist_title), trailing = {
        val checked = items.count { it.checked }
        val description = stringResource(R.string.detail_checklist_progress, checked, items.size)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.detail_checklist_count, checked, items.size),
                style = ZeroTheme.tabularTypography.dateCompact, color = colors.textSecondary,
                modifier = Modifier.semantics { contentDescription = description })
            Box {
                IconButton(onClick = { manage = true }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Rounded.MoreHoriz, stringResource(R.string.checklist_actions), tint = colors.textSecondary)
                }
                DropdownMenu(expanded = manage, onDismissRequest = { manage = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.checklist_batch_add)) },
                        onClick = { manage = false; batchAdd = true })
                    if (items.isNotEmpty()) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.checklist_copy_open)) }, enabled = checked < items.size,
                            onClick = {
                                manage = false
                                val text = items.filterNot { it.checked }.joinToString("\n") { checklistLabel(it.text).plainText() }
                                clipboard.setText(AnnotatedString(text))
                                if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, R.string.checklist_copied, android.widget.Toast.LENGTH_SHORT).show()
                            })
                        DropdownMenuItem(text = { Text(stringResource(if (hideDone) R.string.checklist_show_all else R.string.checklist_hide_done)) },
                            onClick = { manage = false; hideDone = !hideDone })
                        DropdownMenuItem(text = { Text(stringResource(R.string.checklist_reuse)) },
                            onClick = { manage = false; reuse = true })
                    }
                }
            }
        }
    }) {
        if (visible.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroCardShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroCardShape)
            ) {
                visible.forEachIndexed { index, item ->
                    TaskChecklistRow(
                        item = item,
                        onToggle = {
                            haptics.reorderTick()
                            onToggle(item.lineIndex)
                        },
                        onEdit = { editingLine = item.lineIndex },
                        onQuantity = { quantityLine = item.lineIndex },
                        onMoveUp = if (!hideDone && index > 0) ({ onMove(item.lineIndex, -1) }) else null,
                        onMoveDown = if (!hideDone && index < visible.lastIndex) ({ onMove(item.lineIndex, 1) }) else null,
                        onRemove = { onRemove(item.lineIndex) },
                        onOpenLink = onOpenLink,
                        modifier = if (index == 0) Modifier else Modifier.hairlineDividerTop()
                    )
                }
            }
        }
        val hint = stringResource(R.string.detail_add_checklist_item)
        TaskDetailAddRow(draft, { draft = it }, stringResource(R.string.checklist_input_hint), hint, multiline = true, onSubmit = ::add)
    }

    if (batchAdd) {
        ChecklistEditDialog(
            initial = "",
            onSave = {
                batchAdd = false
                onAdd(it)
                haptics.confirm()
            },
            onDismiss = { batchAdd = false },
            title = stringResource(R.string.checklist_batch_add),
            hint = stringResource(R.string.checklist_batch_hint),
            multiline = true
        )
    }
    if (reuse) {
        ChecklistEditDialog(taskTitle + stringResource(R.string.task_copy_suffix),
            onSave = { reuse = false; onReuse(it.trim()) }, onDismiss = { reuse = false },
            title = stringResource(R.string.checklist_reuse), hint = stringResource(R.string.web_title))
    }
    quantityLine?.let { line ->
        items.firstOrNull { it.lineIndex == line }?.let { item ->
            val label = checklistLabel(item.text)
            ChecklistEditDialog(label.quantity.orEmpty(), title = stringResource(R.string.checklist_quantity),
                hint = stringResource(R.string.checklist_quantity_hint),
                valid = { it.isBlank() || checklistQuantity(it) != null },
                onSave = { value ->
                    val amount = checklistQuantity(value)
                    onRename(line, if (amount == null) label.name else "${label.name} *$amount")
                    quantityLine = null
                }, onDismiss = { quantityLine = null })
        }
    }
    editingLine?.let { line ->
        items.firstOrNull { it.lineIndex == line }?.let { item ->
            ChecklistEditDialog(
                initial = item.text,
                onSave = { label ->
                    onRename(line, label)
                    editingLine = null
                },
                onDismiss = { editingLine = null }
            )
        }
    }
}

@Composable
private fun TaskChecklistRow(
    item: MarkdownChecklistItem,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onQuantity: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
    onRemove: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val label = remember(item.text) { checklistLabel(item.text) }
    var menuOpen by remember(item.lineIndex) { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .toggleable(value = item.checked, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = item.text },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(ZeroSmallShape)
                    .background(if (item.checked) colors.accent else colors.background)
                    .hairlineBorder(shape = ZeroSmallShape, color = if (item.checked) colors.accent else colors.textMuted),
                contentAlignment = Alignment.Center
            ) {
                if (item.checked) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(12.dp))
                }
            }
        }
        Text(
            text = renderInlineMarkdown(label.name, colors.accent, colors.surfaceElevated, onOpenLink),
            style = MaterialTheme.typography.bodyMedium.copy(
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
            ),
            color = if (item.checked) colors.textMuted else colors.textPrimary,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp)
        )
        label.quantity?.let { amount ->
            TextButton(onClick = onQuantity, modifier = Modifier.widthIn(min = 44.dp, max = 112.dp).heightIn(min = 44.dp)) {
                Text(amount, style = ZeroTheme.tabularTypography.dateCompact, color = colors.accent,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.MoreHoriz,
                    contentDescription = stringResource(R.string.detail_checklist_item_actions),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.checklist_quantity)) },
                    onClick = { menuOpen = false; onQuantity() })
                if (onMoveUp != null) DropdownMenuItem(text = { Text(stringResource(R.string.web_move_up)) },
                    onClick = { menuOpen = false; onMoveUp() })
                if (onMoveDown != null) DropdownMenuItem(text = { Text(stringResource(R.string.web_move_down)) },
                    onClick = { menuOpen = false; onMoveDown() })
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.detail_edit_checklist_item)) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.detail_remove_checklist_item), color = colors.priorityUrgent) },
                    onClick = {
                        menuOpen = false
                        onRemove()
                    }
                )
            }
        }
    }
}

@Composable
private fun ChecklistTextInput(
    value: String,
    onEdit: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    multiline: Boolean = false,
    imeDone: Boolean = true
) {
    val colors = ZeroTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onEdit,
        modifier = modifier,
        singleLine = !multiline,
        maxLines = if (multiline) 8 else 1,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = if (imeDone) ImeAction.Done else ImeAction.Default),
        keyboardActions = if (imeDone) KeyboardActions(onDone = { onSubmit() }) else KeyboardActions.Default,
        decorationBox = { field ->
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                contentAlignment = if (multiline && !imeDone) Alignment.TopStart else Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = colors.textMuted)
                }
                field()
            }
        }
    )
}

@Composable
private fun ChecklistEditDialog(
    initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit,
    title: String = stringResource(R.string.detail_edit_checklist_item), hint: String = title,
    multiline: Boolean = false,
    valid: (String) -> Boolean = { it.isNotBlank() }
) {
    val colors = ZeroTheme.colors
    var draft by rememberSaveable { mutableStateOf(initial) }
    fun save() {
        if (valid(draft)) onSave(draft)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(ZeroCardShape)
                .background(colors.surfaceElevated)
                .hairlineBorder(shape = ZeroCardShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (multiline) 120.dp else 48.dp)
                    .clip(ZeroSmallShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .padding(horizontal = 12.dp, vertical = if (multiline) 8.dp else 0.dp),
                contentAlignment = if (multiline) Alignment.TopStart else Alignment.CenterStart
            ) {
                ChecklistTextInput(draft, { draft = it }, hint, ::save, Modifier.fillMaxWidth(), multiline = multiline, imeDone = !multiline)
            }
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(onClick = ::save, enabled = valid(draft), modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
internal fun TaskDetailAddRow(value: String, onEdit: (String) -> Unit, placeholder: String, actionLabel: String, multiline: Boolean = false, onSubmit: () -> Unit) {
    val colors = ZeroTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(ZeroSmallShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroSmallShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChecklistTextInput(
            value = value,
            onEdit = onEdit,
            placeholder = placeholder,
            onSubmit = onSubmit,
            multiline = multiline,
            modifier = Modifier.weight(1f).padding(start = 12.dp)
        )
        IconButton(onClick = onSubmit, enabled = value.isNotBlank(), modifier = Modifier.size(48.dp)) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = actionLabel,
                tint = if (value.isBlank()) colors.textMuted else colors.accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
