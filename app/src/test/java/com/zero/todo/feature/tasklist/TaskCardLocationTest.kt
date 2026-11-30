package com.zero.todo.feature.tasklist

import com.zero.todo.domain.model.FolderBadgeDisplay
import com.zero.todo.domain.model.TaskItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaskCardLocationTest {
    private val root = TaskItem(id = "shop", title = "New shop", folderId = "a")
    private val child = TaskItem(id = "setup", title = "Setup", parentTaskId = root.id)
    private val leaf = TaskItem(id = "check", title = "Check", parentTaskId = child.id, folderId = "b")
    private val separate = TaskItem(id = "daily", title = "Daily", folderId = "b")
    private val folders = mapOf("a" to "J+", "b" to "Daily")
    private val tasks = listOf(root, child, leaf, separate)

    @Test fun nestedTaskUsesProjectOutsideTheListAndRootUsesFolder() {
        val labels = taskCardLocations(tasks, listOf(leaf, separate), emptyMap(), folders)
        assertEquals(TaskCardLocation("New shop", null), labels[leaf.id])
        assertEquals("Daily", labels[separate.id]?.folder?.leaf)
        val scoped = taskCardLocations(tasks, tasks, emptyMap(), folders, "a")
        assertNull(scoped[root.id])
        assertEquals("New shop", scoped[leaf.id]?.project)
    }

    @Test fun onlyProjectsPresentInTheListCanRequireAFolderQualifier() {
        val other = root.copy(id = "another", folderId = "b")
        val second = child.copy(id = "second", parentTaskId = other.id)
        val all = tasks + listOf(other, second)
        val paths = mapOf("a" to "Work/J+", "b" to "Work/Daily")
        val both = taskCardLocations(all, listOf(leaf, second), emptyMap(), folders, folderPaths = paths)
        assertEquals("Work/J+", both[leaf.id]?.folder?.fullText)
        assertEquals("Work/Daily", both[second.id]?.folder?.fullText)
        assertNull(taskCardLocations(all, listOf(leaf), emptyMap(), folders)[leaf.id]?.folder)
        val rootOnly = taskCardLocations(all, listOf(other, leaf), emptyMap(), folders)
        assertEquals("J+", rootOnly[leaf.id]?.folder?.leaf)
    }

    @Test fun missingAncestryAndUnfiledTasksDoNotInventProjectNames() {
        val missing = leaf.copy(parentTaskId = "unavailable")
        val standalone = separate.copy(folderId = null)
        val cycle = child.copy(parentTaskId = child.id)
        val all = listOf(missing, standalone, cycle)
        val labels = taskCardLocations(all, all, mapOf("b" to FolderBadgeDisplay("Home/", "Daily")), folders)
        assertEquals("Home/Daily", labels[missing.id]?.folder?.fullText)
        assertNull(labels[missing.id]?.project)
        assertNull(labels[standalone.id])
        assertNull(labels[cycle.id])
    }
}
