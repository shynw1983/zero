package com.zero.todo.feature.tasklist

import com.zero.todo.core.designsystem.ZeroDimens
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.material.icons.rounded.Add
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.common.ZeroDateFormatter
import com.zero.todo.core.designsystem.ZeroCapsuleShape
import com.zero.todo.core.designsystem.ZeroCardShape
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.priorityTextLabel
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.rememberZeroHaptics
import com.zero.todo.core.nlp.ParsedQuickInput
import com.zero.todo.core.nlp.QuickInputParser
import com.zero.todo.core.nlp.QuickInputTokenType
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.feature.calendar.ZeroMiniCalendarDialog
import java.time.LocalDate

data class FolderPathSuggestion(
    val folderId: String,
    val fullPath: String
)

/**
 * ZERO's Anti-Procrastination Command-First Quick Input Capsule.
 * - Real-time inline token highlighting via [QuickInputVisualTransformation]
 * - Live minimalist preview capsules below the field (Date/Time, /Folder, !1-!4, #Tag)
 * - Autocomplete dropdown when typing `/...`
 * - Continuous Entry Mode (Enter/Done saves, clears field, keeps keyboard open)
 * - Long-press voice capture entry launching Android SpeechRecognizer
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun QuickInputCapsule(
    text: String,
    parsed: ParsedQuickInput,
    folderSuggestions: List<FolderPathSuggestion>,
    continuousEntryEnabled: Boolean,
    focusRequester: FocusRequester,
    onEditText: ((String) -> String) -> Unit,
    onSubmit: () -> Unit,
    onToggleContinuousEntry: () -> Unit,
    onVoiceInputRecognized: (String) -> Unit,
    aiConfigured: Boolean = false,
    onOpenAiCapture: (initialText: String, autoLaunchCamera: Boolean, autoAnalyze: Boolean) -> Unit = { _, _, _ -> },
    onOpenAiImage: (String, String) -> Unit = { _, _ -> },
    currentDate: LocalDate = LocalDate.now(),
    plannedDate: LocalDate? = null,
    onPlanDateChange: (LocalDate?) -> Unit = {},
    frostedGlass: Boolean = false,
    frostedDark: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val haptics = rememberZeroHaptics()
    val context = LocalContext.current
    val activeLocale = LocalConfiguration.current.locales[0]
    val focusManager = LocalFocusManager.current
    val voicePromptText = stringResource(R.string.quick_input_voice_prompt)
    val voiceUnavailableText = stringResource(R.string.quick_input_voice_unavailable)

    var isFocused by remember { mutableStateOf(false) }
    var showDatePickerDialog by remember { mutableStateOf(false) }
    var voiceStatusNotice by remember { mutableStateOf<String?>(null) }

    var showAddTray by remember { mutableStateOf(false) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onOpenAiImage(text, uri.toString())
    }
    fun setPlanDate(date: LocalDate?) {
        onPlanDateChange(date)
        focusRequester.requestFocus()
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim()
            if (!spoken.isNullOrEmpty()) {
                voiceStatusNotice = null
                haptics.confirm()
                onVoiceInputRecognized(spoken)
                runCatching { focusRequester.requestFocus() }
            }
        }
    }

    fun launchAiVoiceInput() {
        haptics.heavyClick()
        voiceStatusNotice = null
        onOpenAiCapture("", false, true)
    }

    fun launchVoiceInput() {
        haptics.heavyClick()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocale.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, voicePromptText)
        }
        try {
            voiceStatusNotice = null
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            if (aiConfigured) {
                voiceStatusNotice = null
                onOpenAiCapture("", false, true)
            } else {
                voiceStatusNotice = voiceUnavailableText
            }
        }
    }

    fun performSubmit() {
        if (text.isBlank()) return
        haptics.confirm()
        showAddTray = false
        onSubmit()
        if (continuousEntryEnabled) {
            focusRequester.requestFocus()
        } else {
            focusManager.clearFocus()
        }
    }

    val tokenVisualTransformation = remember(parsed, colors) {
        QuickInputVisualTransformation(
            parsed = parsed,
            dateColor = colors.accent,
            folderColor = colors.textPrimary,
            priorityColor = colors.accent,
            tagColor = colors.textSecondary,
            subtleBg = colors.accentSubtle
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Folder path autocomplete strip when typing `/...`
        AnimatedVisibility(visible = parsed.activeFolderQuery != null && folderSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ZeroCardShape)
                    .background(colors.surfaceElevated)
                    .hairlineBorder(shape = ZeroCardShape)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.quick_input_route),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
                folderSuggestions.forEach { suggestion ->
                    Row(
                        modifier = Modifier
                            .clip(ZeroSmallShape)
                            .background(colors.surface)
                            .hairlineBorder(shape = ZeroSmallShape)
                            .clickable {
                                haptics.reorderTick()
                                onEditText { QuickInputParser.selectFolderSuggestion(it, suggestion.fullPath) }
                            }
                            .heightIn(min = ZeroDimens.ToolbarControl)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "/${suggestion.fullPath}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }

        // Only the title row owns the capsule border and focus gesture.
        val glassBase = when {
            !frostedGlass -> colors.surfaceElevated
            frostedDark -> Color(0xB8141822)
            else -> Color(0xD9FFFFFF)
        }
        val glassBorder = when {
            isFocused -> colors.accent
            !frostedGlass -> colors.hairlineBorder
            frostedDark -> Color.White.copy(alpha = 0.16f)
            else -> Color.Black.copy(alpha = 0.10f)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .background(glassBase)
                .then(
                    if (frostedGlass) {
                        Modifier.background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (frostedDark) 0.10f else 0.40f),
                                    Color.Transparent
                                )
                            )
                        )
                    } else {
                        Modifier
                    }
                )
                .hairlineBorder(
                    shape = CircleShape,
                    color = glassBorder
                )
                .combinedClickable(
                    onClick = { focusRequester.requestFocus() },
                    onLongClick = { launchVoiceInput() }
                )
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val plusRotation by animateFloatAsState(
                targetValue = if (showAddTray) 45f else 0f,
                animationSpec = tween(180),
                label = "quickAddRotation"
            )
            Box(
                modifier = Modifier
                    .size(ZeroDimens.ToolbarControl)
                    .clip(CircleShape)
                    .background(if (showAddTray) colors.accentSubtle else Color.Transparent)
                    .clickable {
                        haptics.reorderTick()
                        showAddTray = !showAddTray
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.more_options),
                    tint = colors.accent,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(plusRotation)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            BasicTextField(
                value = text,
                onValueChange = { updated ->
                    voiceStatusNotice = null
                    onEditText { updated }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                cursorBrush = SolidColor(colors.accent),
                visualTransformation = tokenVisualTransformation,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { performSubmit() }),
                modifier = Modifier.weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth().heightIn(min = ZeroDimens.ToolbarControl), contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) {
                            Text(
                                stringResource(R.string.quick_input_placeholder),
                                modifier = Modifier.padding(start = 2.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        field()
                    }
                }
            )

            Spacer(modifier = Modifier.width(6.dp))

            // Voice-to-Task button (tap: dictation, long-press: AI voice) & Send button (long-press: AI breakdown)
            if (text.isBlank()) {
                Box(
                    modifier = Modifier
                        .size(ZeroDimens.ToolbarControl)
                        .clip(CircleShape)
                        .background(colors.surface)
                        .hairlineBorder(shape = CircleShape)
                        .combinedClickable(
                            onClick = {
                                showAddTray = false
                                launchVoiceInput()
                            },
                            onLongClick = {
                                showAddTray = false
                                launchAiVoiceInput()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_voice_capture),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                    if (aiConfigured) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 9.dp, end = 9.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(colors.accent)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(ZeroDimens.ToolbarControl)
                        .clip(CircleShape)
                        .background(colors.accent)
                        .combinedClickable(
                            onClick = { performSubmit() },
                            onLongClick = {
                                showAddTray = false
                                haptics.heavyClick()
                                onOpenAiCapture(text, false, true)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowUpward,
                        contentDescription = stringResource(R.string.cd_save_task),
                        tint = colors.onAccent,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Live NLP Parsed Preview Capsules Row
        AnimatedVisibility(
            visible = parsed.hasStructuredTokens || voiceStatusNotice != null ||
                (plannedDate != null && !isFocused && text.isNotBlank())
        ) {
            if (voiceStatusNotice != null) {
                Text(
                    text = voiceStatusNotice!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (plannedDate != null && !isFocused) {
                        QuickHelperChip(
                            icon = Icons.Rounded.Close,
                            label = stringResource(
                                R.string.quick_plan_date,
                                ZeroDateFormatter.formatMonthDayWeekday(plannedDate, activeLocale)
                            ),
                            onClick = { setPlanDate(null) }
                        )
                    }
                    if (parsed.dueDateMillis != null) {
                        ParsedPreviewChip(
                            icon = Icons.Rounded.Schedule,
                            label = stringResource(
                                R.string.quick_deadline_date,
                                ZeroDateFormatter.formatDueDate(
                                    dueDateMillis = parsed.dueDateMillis,
                                    isAllDay = parsed.isAllDay,
                                    locale = activeLocale
                                )
                            ),
                            accent = colors.accent,
                            useTabularFont = true
                        )
                    }

                    if (parsed.folderPath != null) {
                        ParsedPreviewChip(
                            icon = Icons.Rounded.Folder,
                            label = "/${parsed.folderPath.joinToString("/")}",
                            accent = colors.textPrimary,
                            useTabularFont = false
                        )
                    }

                    if (parsed.priority != TaskPriority.NONE) {
                        val pColor = when (parsed.priority) {
                            TaskPriority.URGENT -> colors.priorityUrgent
                            TaskPriority.HIGH -> colors.priorityHigh
                            TaskPriority.MEDIUM -> colors.priorityMedium
                            TaskPriority.NONE -> colors.textMuted
                        }
                        ParsedPreviewChip(
                            icon = Icons.Rounded.Flag,
                            label = priorityTextLabel(parsed.priority),
                            accent = pColor,
                            useTabularFont = false
                        )
                    }

                    parsed.tags.forEach { tag ->
                        ParsedPreviewChip(
                            icon = Icons.Rounded.Tag,
                            label = tag,
                            accent = colors.textSecondary,
                            useTabularFont = false
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isFocused || showAddTray,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
        ) {
            AnimatedContent(
                targetState = showAddTray,
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                label = "quickInputTray"
            ) { trayOpen ->
                if (trayOpen) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        QuickHelperChip(
                            icon = Icons.Rounded.PhotoCamera,
                            label = stringResource(R.string.ai_capture_camera_btn)
                        ) {
                            haptics.reorderTick()
                            showAddTray = false
                            onOpenAiCapture(text, true, false)
                        }
                        QuickHelperChip(
                            icon = Icons.Rounded.PhotoLibrary,
                            label = stringResource(R.string.ai_capture_gallery_btn)
                        ) {
                            haptics.reorderTick()
                            showAddTray = false
                            if (aiConfigured) gallery.launch("image/*") else onOpenAiCapture(text, false, false)
                        }
                        QuickHelperChip(
                            icon = Icons.Rounded.AutoAwesome,
                            label = stringResource(R.string.ai_capture_title)
                        ) {
                            haptics.reorderTick()
                            showAddTray = false
                            onOpenAiCapture(text, false, text.isNotBlank())
                        }
                    }
                } else {
                    val tomorrow = currentDate.plusDays(1)
                    val customDate = plannedDate?.takeUnless { it == currentDate || it == tomorrow }
                    QuickShortcutRow(buildList {
                        if (text.isNotBlank()) {
                            add(QuickShortcut(
                                icon = Icons.Rounded.AutoAwesome,
                                label = stringResource(R.string.quick_ai_breakdown),
                                collapsible = true, isSelected = true
                            ) {
                                haptics.heavyClick()
                                showAddTray = false
                                onOpenAiCapture(text, false, true)
                            })
                        }
                        add(QuickShortcut(label = stringResource(R.string.quick_today), isSelected = plannedDate == currentDate) {
                            haptics.reorderTick()
                            setPlanDate(currentDate)
                        })
                        add(QuickShortcut(label = stringResource(R.string.quick_tomorrow), isSelected = plannedDate == tomorrow) {
                            haptics.reorderTick()
                            setPlanDate(tomorrow)
                        })
                        add(QuickShortcut(
                            icon = Icons.Rounded.CalendarMonth,
                            label = customDate?.let { ZeroDateFormatter.formatMonthDayWeekday(it, activeLocale) }
                                ?: stringResource(R.string.detail_pick_calendar),
                            collapsible = true, isSelected = customDate != null
                        ) {
                            haptics.reorderTick()
                            showDatePickerDialog = true
                        })
                        add(QuickShortcut(icon = Icons.Rounded.Flag, label = stringResource(R.string.quick_priority_token),
                            description = stringResource(R.string.priority_label_urgent)) {
                            haptics.reorderTick()
                            onEditText { QuickInputParser.setPriorityShortcut(it, TaskPriority.URGENT) }
                            focusRequester.requestFocus()
                        })
                        add(QuickShortcut(icon = Icons.Rounded.Folder, label = stringResource(R.string.quick_folder_token),
                            description = stringResource(R.string.widget_config_pick_folder)) {
                            haptics.reorderTick()
                            onEditText(QuickInputParser::startFolderQuery)
                            focusRequester.requestFocus()
                        })
                        add(QuickShortcut(
                            icon = Icons.Rounded.AllInclusive,
                            label = stringResource(R.string.quick_continuous_short),
                            collapsible = true, isSelected = continuousEntryEnabled
                        ) {
                            haptics.reorderTick()
                            onToggleContinuousEntry()
                            focusRequester.requestFocus()
                        })
                    })
                }
            }
        }
    }

    if (showDatePickerDialog) {
        ZeroMiniCalendarDialog(
            selectedDate = plannedDate,
            onSelectDate = ::setPlanDate,
            onClearDate = { setPlanDate(null) },
            onDismiss = { showDatePickerDialog = false }
        )
    }
}

private data class QuickShortcut(
    val label: String,
    val icon: ImageVector? = null,
    val isSelected: Boolean? = null,
    val collapsible: Boolean = false,
    val description: String? = null,
    val onClick: () -> Unit
)

@Composable
private fun QuickShortcutRow(shortcuts: List<QuickShortcut>) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = ZeroTheme.tabularTypography.dateCompact
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = constraints.maxWidth
        val labels = shortcuts.map { measurer.measure(it.label, style, softWrap = false).size.width }
        fun widths(padding: Dp, iconsOnly: Boolean): List<Int> = with(density) {
            shortcuts.mapIndexed { i, item ->
                val iconOnly = iconsOnly && item.collapsible
                val content = when {
                    iconOnly -> 18.dp.roundToPx()
                    item.icon != null -> labels[i] + 12.dp.roundToPx() + 4.dp.roundToPx()
                    else -> labels[i]
                }
                val itemPadding = if (iconOnly) 0.dp else padding
                maxOf(ZeroDimens.ToolbarControl.roundToPx(), content + 2 * itemPadding.roundToPx())
            }
        }
        fun fits(widths: List<Int>, gap: Dp) =
            widths.sum() + with(density) { gap.roundToPx() } * (widths.size - 1) <= available

        val regular = widths(8.dp, false)
        val tight = !fits(regular, 6.dp)
        val full = if (tight) widths(2.dp, false) else regular
        val iconWidthsPadded = widths(2.dp, true)
        val iconWidthsTight = widths(0.dp, true)
        val compactPadded = tight && !fits(full, 2.dp) && fits(iconWidthsPadded, 1.dp)
        val compactTight = tight && !fits(full, 2.dp) && !compactPadded && fits(iconWidthsTight, 1.dp)
        val compact = compactPadded || compactTight
        val gap = when {
            compact -> 1.dp
            tight -> 2.dp
            else -> 6.dp
        }
        val padding = when {
            compactPadded -> 2.dp
            compactTight -> 0.dp
            tight -> 2.dp
            else -> 8.dp
        }
        val natural = when {
            compactPadded -> iconWidthsPadded
            compactTight -> iconWidthsTight
            else -> full
        }
        // When even the compact row cannot fit, restore captions and split into balanced rows.
        fun rows(indices: List<Int>): List<List<Int>> {
            if (indices.size == 1 || fits(indices.map(natural::get), gap)) return listOf(indices)
            val middle = (indices.size + 1) / 2
            return rows(indices.take(middle)) + rows(indices.drop(middle))
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (indices in rows(shortcuts.indices.toList())) {
                val extra = (available - indices.sumOf(natural::get) -
                    with(density) { gap.roundToPx() } * (indices.size - 1)).coerceAtLeast(0)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    indices.forEachIndexed { pos, i ->
                        val item = shortcuts[i]
                        val width = natural[i] + extra / indices.size + (if (pos < extra % indices.size) 1 else 0)
                        QuickHelperChip(
                            label = item.label, icon = item.icon, isSelected = item.isSelected,
                            modifier = Modifier.width(with(density) { width.coerceAtMost(available).toDp() }),
                            padding = if (compact && item.collapsible) 0.dp else padding,
                            showLabel = !(compact && item.collapsible),
                            description = item.description, onClick = item.onClick
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickHelperChip(
    label: String,
    icon: ImageVector? = null,
    isSelected: Boolean? = null,
    modifier: Modifier = Modifier,
    padding: Dp = 8.dp,
    showLabel: Boolean = true,
    description: String? = null,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val accessibleLabel = description ?: label.takeUnless { showLabel }
    Row(
        modifier = modifier
            .clip(ZeroSmallShape)
            .background(if (isSelected == true) colors.accentSubtle else colors.surface)
            .hairlineBorder(shape = ZeroSmallShape, color = if (isSelected == true) colors.accent else colors.hairlineBorder)
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (accessibleLabel != null) Modifier.semantics { contentDescription = accessibleLabel } else Modifier)
            .then(if (isSelected != null) Modifier.semantics { selected = isSelected } else Modifier)
            .widthIn(min = ZeroDimens.ToolbarControl)
            .heightIn(min = ZeroDimens.ToolbarControl)
            .padding(horizontal = padding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(if (showLabel) 12.dp else 18.dp)
            )
        }
        if (showLabel) Text(
            text = label,
            style = tabular.dateCompact,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun ParsedPreviewChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    useTabularFont: Boolean
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography

    Row(
        modifier = Modifier
            .clip(ZeroSmallShape)
            .background(colors.surface)
            .hairlineBorder(shape = ZeroSmallShape, color = accent.copy(alpha = 0.55f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = label,
            style = if (useTabularFont) tabular.dateCompact else MaterialTheme.typography.labelSmall,
            color = accent
        )
    }
}

private class QuickInputVisualTransformation(
    private val parsed: ParsedQuickInput,
    private val dateColor: Color,
    private val folderColor: Color,
    private val priorityColor: Color,
    private val tagColor: Color,
    private val subtleBg: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (parsed.tokens.isEmpty() || parsed.rawInput != text.text) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val highlighted = buildAnnotatedString {
            append(text.text)
            for (token in parsed.tokens) {
                val start = token.range.first.coerceIn(0, text.length)
                val endExclusive = (token.range.last + 1).coerceIn(start, text.length)
                if (start < endExclusive) {
                    val style = when (token.type) {
                        QuickInputTokenType.DATE_TIME -> SpanStyle(
                            color = dateColor,
                            fontWeight = FontWeight.Medium
                        )
                        QuickInputTokenType.FOLDER -> SpanStyle(
                            color = folderColor,
                            background = subtleBg,
                            fontWeight = FontWeight.Medium
                        )
                        QuickInputTokenType.PRIORITY -> SpanStyle(
                            color = priorityColor,
                            fontWeight = FontWeight.Medium
                        )
                        QuickInputTokenType.TAG -> SpanStyle(
                            color = tagColor,
                            background = subtleBg
                        )
                    }
                    addStyle(style, start, endExclusive)
                }
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}
