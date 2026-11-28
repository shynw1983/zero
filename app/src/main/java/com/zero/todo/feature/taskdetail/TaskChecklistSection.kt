package com.zero.todo.feature.taskdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
    onOpenLink: (String) -> Unit
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    var draft by rememberSaveable(taskId) { mutableStateOf("") }
    var editingLine by rememberSaveable(taskId) { mutableStateOf<Int?>(null) }

    fun add() {
        if (draft.isBlank()) return
        onAdd(draft)
        draft = ""
        haptics.reorderTick()
    }

    Column(
        modifier = Modifier.fillMaxWidth().hairlineDividerTop().padding(top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.detail_checklist_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted
            )
            if (items.isNotEmpty()) {
                val checked = items.count { it.checked }
                val description = stringResource(R.string.detail_checklist_progress, checked, items.size)
                Text(
                    text = stringResource(R.string.detail_checklist_count, checked, items.size),
                    style = ZeroTheme.tabularTypography.dateCompact,
                    color = colors.textSecondary,
                    modifier = Modifier.semantics { contentDescription = description }
                )
            }
        }
        if (items.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroCardShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroCardShape)
            ) {
                items.forEachIndexed { index, item ->
                    TaskChecklistRow(
                        item = item,
                        onToggle = {
                            haptics.reorderTick()
                            onToggle(item.lineIndex)
                        },
                        onEdit = { editingLine = item.lineIndex },
                        onRemove = { onRemove(item.lineIndex) },
                        onOpenLink = onOpenLink,
                        modifier = if (index == 0) Modifier else Modifier.hairlineDividerTop()
                    )
                }
            }
        }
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
                value = draft,
                onEdit = { draft = it },
                placeholder = stringResource(R.string.detail_add_checklist_item),
                onSubmit = ::add,
                modifier = Modifier.weight(1f).padding(start = 12.dp)
            )
            IconButton(onClick = ::add, enabled = draft.isNotBlank(), modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.detail_add_checklist_item),
                    modifier = Modifier.size(18.dp)
                )
            }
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
    onRemove: () -> Unit,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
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
            text = renderInlineMarkdown(item.text, colors.accent, colors.surfaceElevated, onOpenLink),
            style = MaterialTheme.typography.bodyMedium.copy(
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None
            ),
            color = if (item.checked) colors.textMuted else colors.textPrimary,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp)
        )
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
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    BasicTextField(
        value = value,
        onValueChange = onEdit,
        modifier = modifier,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSubmit() }),
        decorationBox = { field ->
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                contentAlignment = Alignment.CenterStart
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
private fun ChecklistEditDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val colors = ZeroTheme.colors
    var draft by rememberSaveable { mutableStateOf(initial) }
    val label = stringResource(R.string.detail_edit_checklist_item)
    fun save() {
        if (draft.isNotBlank()) onSave(draft)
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
            Text(label, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(ZeroSmallShape)
                    .background(colors.surface)
                    .hairlineBorder(shape = ZeroSmallShape)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                ChecklistTextInput(draft, { draft = it }, label, ::save, Modifier.fillMaxWidth())
            }
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_cancel))
                }
                TextButton(onClick = ::save, enabled = draft.isNotBlank(), modifier = Modifier.heightIn(min = 44.dp)) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}
