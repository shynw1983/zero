package com.zero.todo.feature.folder

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInbox
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zero.todo.R
import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.core.designsystem.ZeroDimens
import com.zero.todo.core.designsystem.ZeroMotion
import com.zero.todo.core.designsystem.ZeroSmallShape
import com.zero.todo.core.designsystem.ZeroTheme
import com.zero.todo.core.designsystem.hairlineBorder
import com.zero.todo.core.designsystem.hairlineDividerBottom
import com.zero.todo.core.designsystem.hairlineDividerTop
import com.zero.todo.core.designsystem.parseFolderColorHex
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.data.repository.TagWithCount
import com.zero.todo.domain.model.Folder
import com.zero.todo.domain.model.FolderNode
import com.zero.todo.domain.model.FolderTreeBuilder
import com.zero.todo.domain.model.TagItem
import com.zero.todo.domain.model.TagNode
import com.zero.todo.domain.model.TagTreeBuilder

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderTreePanel(
    folderTree: List<FolderNode>,
    folderColorHexById: Map<String, String> = emptyMap(),
    tagsWithCounts: List<TagWithCount>,
    selectedDestination: NavigationDestination,
    smartViewCounts: SmartViewCounts,
    triageCount: Int,
    includeSubfolders: Boolean,
    isDarkTheme: Boolean,
    activeAccent: ZeroAccent,
    onSelectDestination: (NavigationDestination) -> Unit,
    onOpenTriage: () -> Unit,
    onToggleFolderExpanded: (folderId: String, isExpanded: Boolean) -> Unit,
    onRequestCreateFolder: (parentFolder: Folder?) -> Unit,
    onRequestFolderMenu: (folder: Folder) -> Unit,
    onToggleTagExpanded: (tagId: String, isExpanded: Boolean) -> Unit = { _, _ -> },
    onRequestCreateTag: (parentTag: TagItem?) -> Unit = {},
    onRequestTagMenu: (tag: TagItem) -> Unit,
    onPlaceFolder: (id: String, parentId: String?, precedingId: String?, followingId: String?) -> Unit,
    onPlaceTag: (id: String, parentId: String?, precedingId: String?, followingId: String?) -> Unit,
    onToggleIncludeSubfolders: () -> Unit,
    onToggleTheme: () -> Unit,
    onToggleAccent: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    savedFilterViews: List<SavedVaultFilterView> = emptyList(),
    activeFilterJson: String? = null,
    onSelectSavedFilterView: (SavedVaultFilterView) -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    unreadActivityCount: Int = 0,
    onMarkActivityRead: () -> Unit = {}
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val visibleNodes = remember(folderTree) { FolderTreeBuilder.flattenVisible(folderTree) }
    val tagTree = remember(tagsWithCounts) { TagTreeBuilder.buildTree(tagsWithCounts) }
    val visibleTagNodes = remember(tagTree) { TagTreeBuilder.flattenVisible(tagTree) }
    val folderRows = remember(visibleNodes) {
        visibleNodes.map { node ->
            SidebarTreeRow(node.folder.id, node.folder.parentId.takeIf { node.depth > 0 }, node.depth)
        }
    }
    val tagRows = remember(visibleTagNodes) {
        visibleTagNodes.map { node ->
            SidebarTreeRow(node.tag.id, node.tag.parentId.takeIf { node.depth > 0 }, node.depth)
        }
    }
    var moveTarget by remember { mutableStateOf<Pair<SidebarTree, String>?>(null) }
    val destinations = remember(folderTree, tagTree) {
        val folders = mutableListOf<TreeDestination>()
        fun addFolders(nodes: List<FolderNode>, prefix: String) {
            for (node in nodes) {
                val path = prefix + node.folder.name
                folders += TreeDestination(node.folder.id, node.folder.parentId, path)
                addFolders(node.children, "$path / ")
            }
        }
        addFolders(folderTree, "")
        val tags = mutableListOf<TreeDestination>()
        fun addTags(nodes: List<TagNode>) {
            for (node in nodes) {
                tags += TreeDestination(node.tag.id, node.tag.parentId, node.fullPath)
                addTags(node.children)
            }
        }
        addTags(tagTree)
        mapOf(SidebarTree.FOLDERS to folders, SidebarTree.TAGS to tags)
    }
    val up = stringResource(R.string.tree_up)
    val down = stringResource(R.string.tree_down)
    val move = stringResource(R.string.tree_move)
    fun moves(tree: SidebarTree, id: String, parent: String?): List<CustomAccessibilityAction> {
        val place = if (tree == SidebarTree.FOLDERS) onPlaceFolder else onPlaceTag
        val siblings = destinations.getValue(tree).filter { it.parent == parent }
        val i = siblings.indexOfFirst { it.id == id }
        return buildList {
            if (i > 0) add(CustomAccessibilityAction(up) { place(id, parent, siblings.getOrNull(i - 2)?.id, siblings[i - 1].id); true })
            if (i >= 0 && i < siblings.lastIndex) add(CustomAccessibilityAction(down) {
                place(id, parent, siblings[i + 1].id, siblings.getOrNull(i + 2)?.id); true
            })
            add(CustomAccessibilityAction(move) { moveTarget = tree to id; true })
        }
    }
    moveTarget?.let { (tree, id) ->
        val all = destinations.getValue(tree)
        // Parents precede descendants in both flattened trees.
        val excluded = mutableSetOf(id)
        val choices = all.filter { row ->
            if (row.parent in excluded) excluded.add(row.id)
            row.id !in excluded
        }
        val place = if (tree == SidebarTree.FOLDERS) onPlaceFolder else onPlaceTag
        fun moveTo(parent: String?) {
            place(id, parent, all.lastOrNull { it.parent == parent && it.id != id }?.id, null)
            moveTarget = null
        }
        AlertDialog(onDismissRequest = { moveTarget = null }, title = { Text(move) }, text = {
            LazyColumn {
                item { TextButton(onClick = { moveTo(null) }) { Text(stringResource(R.string.sidebar_move_to_top_level)) } }
                items(choices, key = { it.id }) { dest ->
                    TextButton(onClick = { moveTo(dest.id) }) { Text(dest.path) }
                }
            }
        }, confirmButton = { TextButton(onClick = { moveTarget = null }) { Text(stringResource(R.string.action_cancel)) } })
    }
    val listState = rememberLazyListState()
    val drag = rememberSidebarTreeDrag(listState)
    val target = drag.target(folderRows, tagRows)
    val targetIndent = ZeroDimens.TreeIndentPerLevel *
        (target?.markerDepth ?: 0).coerceAtMost(ZeroDimens.MaxVisibleTreeDepth)
    val destination = target?.let { Triple(it.parentId, it.precedingId, it.followingId) }
    LaunchedEffect(drag, destination) {
        if (destination != null) drag.tickForDropTarget()
    }

    fun drop(tree: SidebarTree, id: String) {
        val dropTarget = drag.target(folderRows, tagRows) ?: return
        val place = if (tree == SidebarTree.FOLDERS) onPlaceFolder else onPlaceTag
        place(id, dropTarget.parentId, dropTarget.precedingId, dropTarget.followingId)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Keep the toolbar divider aligned with the adjacent VAULT pane.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hairlineDividerBottom()
                .padding(horizontal = ZeroDimens.PaneGutter, vertical = ZeroDimens.ToolbarInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "ZERO",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(ZeroDimens.ToolbarControl)
                        .clip(ZeroSmallShape)
                        .hairlineBorder(shape = ZeroSmallShape)
                        .clickable(onClick = onToggleAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(activeAccent.colorFor(isDarkTheme))
                    )
                }

                Box(
                    modifier = Modifier
                        .size(ZeroDimens.ToolbarControl)
                        .clip(ZeroSmallShape)
                        .hairlineBorder(shape = ZeroSmallShape)
                        .clickable(onClick = onToggleTheme),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = stringResource(R.string.cd_toggle_theme),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(ZeroDimens.ToolbarControl)
                        .clip(ZeroSmallShape)
                        .hairlineBorder(shape = ZeroSmallShape)
                        .clickable(onClick = onOpenSettings),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Box(Modifier.weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().onGloballyPositioned { drag.listCoordinates = it },
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                if (unreadActivityCount > 0) {
                    item(key = "unread_activity_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .heightIn(min = 44.dp)
                                .clip(ZeroSmallShape)
                                .background(colors.accentSubtle)
                                .hairlineBorder(shape = ZeroSmallShape, color = colors.accent.copy(alpha = 0.5f))
                                .clickable { onMarkActivityRead() }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.activity_unread_badge, unreadActivityCount),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent
                            )
                            Text(
                                text = stringResource(R.string.action_clear),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
                if (triageCount > 0) {
                    item(key = "quick_triage_banner") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .heightIn(min = ZeroDimens.RowHeight)
                                .clip(ZeroSmallShape)
                                .background(colors.accentSubtle)
                                .hairlineBorder(shape = ZeroSmallShape, color = colors.accent)
                                .clickable(onClick = onOpenTriage)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.triage_title),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.accent
                                )
                            }
                            Text(
                                text = triageCount.toString().padStart(2, '0'),
                                style = tabular.counter,
                                color = colors.accent
                            )
                        }
                    }
                }

                item(key = "smart_inbox") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_inbox),
                        icon = Icons.Rounded.Inbox,
                        count = smartViewCounts.inbox,
                        selected = selectedDestination == NavigationDestination.Inbox,
                        onClick = { onSelectDestination(NavigationDestination.Inbox) }
                    )
                }
                item(key = "smart_today") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_today),
                        icon = Icons.Rounded.Today,
                        count = smartViewCounts.today,
                        hasAlertDot = smartViewCounts.overdue > 0,
                        selected = selectedDestination == NavigationDestination.Today,
                        onClick = { onSelectDestination(NavigationDestination.Today) }
                    )
                }
                item(key = "smart_tomorrow") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_tomorrow),
                        icon = Icons.Rounded.WbSunny,
                        count = smartViewCounts.tomorrow,
                        selected = selectedDestination == NavigationDestination.Tomorrow,
                        onClick = { onSelectDestination(NavigationDestination.Tomorrow) }
                    )
                }
                item(key = "smart_next7") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_next_7_days),
                        icon = Icons.Rounded.CalendarMonth,
                        count = smartViewCounts.next7Days,
                        selected = selectedDestination == NavigationDestination.Next7Days,
                        onClick = { onSelectDestination(NavigationDestination.Next7Days) }
                    )
                }
                item(key = "smart_calendar") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_calendar),
                        icon = Icons.Rounded.CalendarMonth,
                        count = 0,
                        selected = selectedDestination == NavigationDestination.Calendar,
                        onClick = { onSelectDestination(NavigationDestination.Calendar) }
                    )
                }
                item(key = "smart_assigned") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_assigned_to_me),
                        icon = Icons.Rounded.Person,
                        count = smartViewCounts.assignedToMe,
                        selected = selectedDestination == NavigationDestination.AssignedToMe,
                        onClick = { onSelectDestination(NavigationDestination.AssignedToMe) }
                    )
                }
                item(key = "smart_all") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_all_tasks),
                        icon = Icons.Rounded.AllInbox,
                        count = smartViewCounts.all,
                        selected = selectedDestination == NavigationDestination.All,
                        onClick = { onSelectDestination(NavigationDestination.All) }
                    )
                }
                item(key = "smart_matrix") {
                    SmartViewRow(
                        label = stringResource(R.string.nav_matrix),
                        icon = Icons.Rounded.GridView,
                        count = 0,
                        selected = selectedDestination == NavigationDestination.Matrix,
                        onClick = { onSelectDestination(NavigationDestination.Matrix) }
                    )
                }
                item(key = "smart_templates") {
                    SmartViewRow(
                        label = stringResource(R.string.templates_title),
                        icon = Icons.Rounded.Layers,
                        count = 0,
                        selected = false,
                        onClick = onOpenTemplates
                    )
                }

                if (savedFilterViews.isNotEmpty()) {
                    item(key = "saved_views_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 4.dp)
                                .hairlineDividerTop()
                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.vault_saved_views_section),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textMuted
                            )
                        }
                    }
                    items(savedFilterViews, key = { "saved_view_" + it.id }) { view ->
                        SmartViewRow(
                            label = view.name.ifBlank { stringResource(R.string.vault_saved_filter_short) },
                            icon = Icons.Rounded.FilterList,
                            count = 0,
                            selected = activeFilterJson == view.filterJson,
                            onClick = { onSelectSavedFilterView(view) }
                        )
                    }
                }

                // Folder Section Header
                item(key = SidebarTree.FOLDERS.headerKey) {
                    Row(
                        modifier = Modifier
                            .sidebarDragDecoration(
                                active = false,
                                zone = target?.takeIf { it.markerKey == SidebarTree.FOLDERS.headerKey }?.zone,
                                accent = colors.accent
                            )
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp)
                            .hairlineDividerTop()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(
                                if (drag.activeTree == SidebarTree.FOLDERS) R.string.sidebar_move_to_top_level
                                else R.string.section_folders
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textMuted
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IncludeSubfoldersPill(
                                includeSubfolders = includeSubfolders,
                                onToggle = onToggleIncludeSubfolders
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(ZeroDimens.ToolbarControl)
                                    .clip(ZeroSmallShape)
                                    .clickable { onRequestCreateFolder(null) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CreateNewFolder,
                                    contentDescription = stringResource(R.string.cd_create_root_folder),
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (visibleNodes.isEmpty()) {
                    item(key = "folders_empty") {
                        Text(
                            text = stringResource(R.string.folders_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                } else {
                    items(
                        items = visibleNodes,
                        key = { SidebarTree.FOLDERS.rowKey(it.folder.id) }
                    ) { node ->
                        val tree = SidebarTree.FOLDERS
                        val id = node.folder.id
                        val isSelected = selectedDestination is NavigationDestination.FolderView &&
                            selectedDestination.folderId == id
                        FolderTreeRow(
                            node = node,
                            isSelected = isSelected,
                            projectColorHex = folderColorHexById[id],
                            showAggregatedCount = includeSubfolders,
                            onSelect = { onSelectDestination(NavigationDestination.FolderView(id)) },
                            onToggleExpand = { onToggleFolderExpanded(id, !node.folder.isExpanded) },
                            onOpenMenu = { onRequestFolderMenu(node.folder) },
                            modifier = Modifier.sidebarDragDecoration(
                                active = drag.isDragging(tree, id),
                                zone = target?.takeIf { it.markerKey == tree.rowKey(id) }?.zone,
                                accent = colors.accent,
                                indent = targetIndent
                            )
                        ) {
                            SidebarTreeGrip(
                                drag = drag, tree = tree, id = id, label = node.folder.name,
                                tint = if (isSelected) colors.textPrimary else colors.textMuted,
                                optionsLabel = stringResource(R.string.cd_folder_options),
                                onOpenMenu = { onRequestFolderMenu(node.folder) },
                                moveActions = moves(tree, id, node.folder.parentId),
                                onDrop = { drop(tree, id) }
                            )
                        }
                    }
                }

                // Tags Section (Hierarchical collapsible Tag Tree with Create / Rename / Move / Delete!)
                item(key = SidebarTree.TAGS.headerKey) {
                    Row(
                        modifier = Modifier
                            .sidebarDragDecoration(
                                active = false,
                                zone = target?.takeIf { it.markerKey == SidebarTree.TAGS.headerKey }?.zone,
                                accent = colors.accent
                            )
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 4.dp)
                            .hairlineDividerTop()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(
                                    if (drag.activeTree == SidebarTree.TAGS) R.string.sidebar_move_to_top_level
                                    else R.string.section_tags
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textMuted
                            )
                            if (tagsWithCounts.isNotEmpty() && drag.activeTree != SidebarTree.TAGS) {
                                Text(
                                    text = tagsWithCounts.size.toString().padStart(2, '0'),
                                    style = tabular.dateCompact,
                                    color = colors.textMuted
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(ZeroDimens.ToolbarControl)
                                .clip(ZeroSmallShape)
                                .clickable { onRequestCreateTag(null) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_create_root_tag),
                                tint = colors.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                if (visibleTagNodes.isEmpty()) {
                    item(key = "tags_empty") {
                        Text(
                            text = stringResource(R.string.tags_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                } else {
                    items(
                        items = visibleTagNodes,
                        key = { SidebarTree.TAGS.rowKey(it.tag.id) }
                    ) { node ->
                        val tree = SidebarTree.TAGS
                        val id = node.tag.id
                        val isSelected = selectedDestination is NavigationDestination.TagView &&
                            selectedDestination.tagId == id
                        TagTreeRow(
                            node = node,
                            selected = isSelected,
                            onSelect = { onSelectDestination(NavigationDestination.TagView(id)) },
                            onToggleExpand = { onToggleTagExpanded(id, !node.tag.isExpanded) },
                            onOpenMenu = { onRequestTagMenu(node.tag) },
                            modifier = Modifier.sidebarDragDecoration(
                                active = drag.isDragging(tree, id),
                                zone = target?.takeIf { it.markerKey == tree.rowKey(id) }?.zone,
                                accent = colors.accent,
                                indent = targetIndent
                            )
                        ) {
                            SidebarTreeGrip(
                                drag = drag, tree = tree, id = id, label = node.tag.name,
                                tint = if (isSelected) colors.textPrimary else colors.textMuted,
                                optionsLabel = stringResource(R.string.cd_tag_options),
                                onOpenMenu = { onRequestTagMenu(node.tag) },
                                moveActions = moves(tree, id, node.tag.parentId),
                                onDrop = { drop(tree, id) }
                            )
                        }
                    }
                }
            }
            SidebarDragPreview(drag)
        }

        // Minimalist status footer with generous 42dp Recycle Bin shortcut
        val trashSelected = selectedDestination == NavigationDestination.Trash
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hairlineDividerTop()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 4.dp)
            ) {
                Text(
                    text = "FOLDERS",
                    style = tabular.dateCompact,
                    color = colors.textMuted
                )
                Text(
                    text = visibleNodes.size.toString().padStart(2, '0'),
                    style = tabular.counter,
                    color = colors.textSecondary
                )
            }

            Row(
                modifier = Modifier
                    .heightIn(min = ZeroDimens.ToolbarControl)
                    .clip(ZeroSmallShape)
                    .background(if (trashSelected) colors.accentSubtle else colors.background)
                    .then(
                        if (trashSelected) Modifier.hairlineBorder(shape = ZeroSmallShape, color = colors.accent)
                        else Modifier
                    )
                    .clickable { onSelectDestination(NavigationDestination.Trash) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.nav_trash),
                    tint = if (trashSelected) colors.accent else colors.textMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.nav_trash),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (trashSelected) colors.accent else colors.textSecondary
                )
                if (smartViewCounts.trash > 0) {
                    Text(
                        text = smartViewCounts.trash.toString(),
                        style = tabular.dateCompact,
                        color = if (trashSelected) colors.accent else colors.textMuted
                    )
                }
            }
        }
    }
}

@Composable
fun IncludeSubfoldersPill(
    includeSubfolders: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = ZeroTheme.colors
    val bgColor = if (includeSubfolders) colors.accentSubtle else colors.surfaceElevated
    val borderColor = if (includeSubfolders) {
        colors.accent.copy(alpha = 0.45f)
    } else {
        colors.hairlineBorder.copy(alpha = 0.7f)
    }
    val textColor = if (includeSubfolders) colors.accent else colors.textSecondary

    Box(
        modifier = modifier
            .heightIn(min = ZeroDimens.ToolbarControl)
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(28.dp)
                .clip(CircleShape)
                .background(bgColor)
                .hairlineBorder(shape = CircleShape, color = borderColor)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(
                    if (includeSubfolders) R.string.filter_include_subfolders else R.string.filter_current_folder
                ),
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SmartViewRow(
    label: String,
    icon: ImageVector,
    count: Int,
    selected: Boolean,
    hasAlertDot: Boolean = false,
    onClick: () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .heightIn(min = ZeroDimens.RowHeight)
            .clip(ZeroSmallShape)
            .background(if (selected) colors.surfaceElevated else colors.background)
            .then(
                if (selected) Modifier.hairlineBorder(shape = ZeroSmallShape) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (hasAlertDot) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(colors.priorityUrgent)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        if (count > 0) {
            Text(
                text = count.toString(),
                style = tabular.counter,
                color = if (selected) colors.accent else colors.textMuted
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TagTreeRow(
    node: TagNode,
    selected: Boolean,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier,
    grip: @Composable () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val hasChildren = node.children.isNotEmpty()
    val chevronRotation by animateFloatAsState(
        targetValue = if (node.tag.isExpanded) 90f else 0f,
        animationSpec = ZeroMotion.FloatSpring,
        label = "tag_tree_chevron"
    )
    val visualDepth = node.depth.coerceAtMost(ZeroDimens.MaxVisibleTreeDepth)
    val indentPadding = ZeroDimens.TreeIndentPerLevel * visualDepth
    val displayedCount = node.totalTaskCount

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .heightIn(min = ZeroDimens.RowHeight)
            .clip(ZeroSmallShape)
            .background(if (selected) colors.surfaceElevated else colors.background)
            .then(if (selected) Modifier.hairlineBorder(shape = ZeroSmallShape) else Modifier)
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onOpenMenu
            )
            .padding(start = 4.dp + indentPadding, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(ZeroDimens.ToolbarControl)
                .clip(ZeroSmallShape)
                .then(if (hasChildren) Modifier.clickable(onClick = onToggleExpand) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            if (hasChildren) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(
                        if (node.tag.isExpanded) R.string.cd_collapse else R.string.cd_expand
                    ),
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        val isPlaceTag = node.tag.isPlaceTag
        val enabledPlacesCount = node.tag.places.count { it.isEnabled }
        Icon(
            imageVector = if (isPlaceTag) Icons.Rounded.LocationOn else Icons.Rounded.Tag,
            contentDescription = null,
            tint = when {
                selected -> colors.accent
                isPlaceTag && enabledPlacesCount > 0 -> colors.accent
                else -> colors.textSecondary
            },
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))

        if (node.depth > ZeroDimens.MaxVisibleTreeDepth) {
            Text(
                text = "L${node.depth + 1}",
                style = tabular.dateCompact,
                color = colors.accent,
                modifier = Modifier
                    .clip(ZeroSmallShape)
                    .background(colors.accentSubtle)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
        ) {
            Text(
                text = node.tag.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) colors.textPrimary else colors.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
        if (isPlaceTag && enabledPlacesCount > 0) {
            Text(
                text = "📍$enabledPlacesCount",
                style = tabular.dateCompact,
                color = colors.accent,
                modifier = Modifier.padding(horizontal = 3.dp)
            )
        }
        if (displayedCount > 0) {
            Text(
                text = displayedCount.toString(),
                style = tabular.counter,
                color = if (selected) colors.accent else colors.textMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        grip()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderTreeRow(
    node: FolderNode,
    isSelected: Boolean,
    projectColorHex: String?,
    showAggregatedCount: Boolean,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier,
    grip: @Composable () -> Unit
) {
    val colors = ZeroTheme.colors
    val tabular = ZeroTheme.tabularTypography
    val hasChildren = node.children.isNotEmpty()
    val visualDepth = node.depth.coerceAtMost(ZeroDimens.MaxVisibleTreeDepth)
    val startIndent = ZeroDimens.TreeIndentPerLevel * visualDepth
    val projectColor = parseFolderColorHex(projectColorHex)

    val chevronRotation by animateFloatAsState(
        targetValue = if (node.folder.isExpanded) 90f else 0f,
        animationSpec = ZeroMotion.FloatSpring,
        label = "folder_chevron_rotation"
    )

    val displayedCount = if (showAggregatedCount) node.totalTaskCount else node.directTaskCount

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .heightIn(min = ZeroDimens.RowHeight)
            .clip(ZeroSmallShape)
            .background(if (isSelected) colors.surfaceElevated else colors.background)
            .then(
                if (isSelected) Modifier.hairlineBorder(shape = ZeroSmallShape) else Modifier
            )
            .combinedClickable(
                onClick = onSelect,
                onLongClick = onOpenMenu
            )
            .padding(start = 4.dp + startIndent, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Folder and tag labels share the same leading column.
        Box(
            modifier = Modifier
                .size(ZeroDimens.ToolbarControl)
                .clip(ZeroSmallShape)
                .then(
                    if (hasChildren) Modifier.clickable(onClick = onToggleExpand) else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (hasChildren) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = stringResource(
                        if (node.folder.isExpanded) R.string.cd_collapse else R.string.cd_expand
                    ),
                    tint = colors.textMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(chevronRotation)
                )
            }
        }

        Icon(
            imageVector = if (hasChildren && node.folder.isExpanded) {
                Icons.Rounded.FolderOpen
            } else {
                Icons.Rounded.Folder
            },
            contentDescription = null,
            tint = when {
                isSelected -> projectColor ?: colors.accent
                projectColor != null -> if (node.depth == 0) projectColor else projectColor.copy(alpha = 0.78f)
                else -> colors.textSecondary
            },
            modifier = Modifier.size(18.dp)
        )

        Spacer(modifier = Modifier.width(8.dp))

        if (node.depth > ZeroDimens.MaxVisibleTreeDepth) {
            Text(
                text = "L${node.depth + 1}",
                style = tabular.dateCompact,
                color = colors.accent,
                modifier = Modifier
                    .clip(ZeroSmallShape)
                    .background(colors.accentSubtle)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState())
        ) {
            Text(
                text = node.folder.name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) colors.textPrimary else colors.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }

        if (displayedCount > 0) {
            Text(
                text = displayedCount.toString(),
                style = tabular.counter,
                color = if (isSelected) colors.accent else colors.textMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        grip()
    }
}

private data class TreeDestination(val id: String, val parent: String?, val path: String)
