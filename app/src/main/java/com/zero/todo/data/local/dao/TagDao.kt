package com.zero.todo.data.local.dao

import com.zero.todo.data.cloud.batchReadOnlyIds
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.zero.todo.data.local.entity.TagEntity
import com.zero.todo.data.local.entity.TagPlaceEntity
import com.zero.todo.data.local.entity.TaskEntity
import com.zero.todo.data.local.entity.TaskTagCrossRef
import com.zero.todo.data.local.entity.TaskWithTags
import com.zero.todo.data.repository.toDomain
import com.zero.todo.domain.model.TagPlacement
import com.zero.todo.domain.model.TagPlacementChange
import com.zero.todo.domain.model.TagTreeBuilder
import kotlinx.coroutines.flow.Flow

data class TagWithTaskCountRow(
    @Embedded val tag: TagEntity,
    val activeTaskCount: Int
)

@Dao
interface TagDao : com.zero.todo.data.cloud.WorkspaceBatchAccess {

    @Query("SELECT * FROM tags WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE ASC")
    fun observeActiveTags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE isDeleted = 0 ORDER BY name COLLATE NOCASE ASC")
    suspend fun getActiveTagsSnapshot(): List<TagEntity>

    @Query(
        """
        SELECT tg.*, COUNT(t.id) AS activeTaskCount
        FROM tags tg
        LEFT JOIN task_tag_cross_ref ref ON tg.id = ref.tagId
        LEFT JOIN tasks t ON t.id = ref.taskId
            AND t.isDeleted = 0 AND t.isCompleted = 0
        WHERE tg.isDeleted = 0
        GROUP BY tg.id
        ORDER BY tg.name COLLATE NOCASE ASC
        """
    )
    fun observeActiveTagsWithCounts(): Flow<List<TagWithTaskCountRow>>

    @Query("SELECT * FROM tags WHERE isDeleted = 0 AND LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getTagByName(name: String): TagEntity?

    @Query(
        """
        SELECT * FROM tags
        WHERE isDeleted = 0
          AND LOWER(name) = LOWER(:name)
          AND ((:parentId IS NULL AND parentId IS NULL) OR parentId = :parentId)
        LIMIT 1
        """
    )
    suspend fun getTagByNameInParent(name: String, parentId: String?): TagEntity?

    @Query("SELECT * FROM tags WHERE id = :id AND isDeleted = 0 LIMIT 1")
    suspend fun getTagById(id: String): TagEntity?

    @Query(
        """
        WITH RECURSIVE tag_tree(id) AS (
            SELECT id FROM tags WHERE id = :rootTagId AND isDeleted = 0
            UNION ALL
            SELECT tg.id FROM tags tg
            INNER JOIN tag_tree tt ON tg.parentId = tt.id
            WHERE tg.isDeleted = 0
        )
        SELECT id FROM tag_tree
        """
    )
    suspend fun getDescendantTagIds(rootTagId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTag(tag: TagEntity)

    @Query("UPDATE tags SET name = :newName, updatedAt = :updatedAt WHERE id = :tagId AND isDeleted = 0")
    suspend fun renameTag(tagId: String, newName: String, updatedAt: Long)

    @Query("UPDATE tags SET isExpanded = :isExpanded, updatedAt = :updatedAt WHERE id = :tagId AND isDeleted = 0")
    suspend fun updateTagExpanded(tagId: String, isExpanded: Boolean, updatedAt: Long)

    @Query("UPDATE tags SET parentId = :newParentId, sortOrder = NULL, updatedAt = :updatedAt WHERE id = :tagId AND isDeleted = 0 AND parentId IS NOT :newParentId")
    suspend fun moveTag(tagId: String, newParentId: String?, updatedAt: Long)

    @Query("UPDATE tags SET sortOrder = :sortOrder, updatedAt = :updatedAt WHERE id = :tagId AND isDeleted = 0")
    suspend fun updateTagSortOrder(tagId: String, sortOrder: Int?, updatedAt: Long)

    @Transaction
    suspend fun moveTagInOrder(tagId: String, direction: Int, updatedAt: Long) {
        if (direction != -1 && direction != 1) return
        val tags = getActiveTagsSnapshot()
        val tag = tags.firstOrNull { it.id == tagId } ?: return
        val siblings = tags.asSequence()
            .filter { it.parentId == tag.parentId }
            .map { it.toDomain() }
            .sortedWith(TagTreeBuilder.siblingOrder)
            .toMutableList()
        val index = siblings.indexOfFirst { it.id == tagId }
        val target = index + direction
        if (target !in siblings.indices) return
        java.util.Collections.swap(siblings, index, target)
        siblings.forEachIndexed { order, sibling ->
            if (sibling.sortOrder != order) updateTagSortOrder(sibling.id, order, updatedAt)
        }
    }

    @Transaction
    suspend fun moveTagBetween(
        tagId: String,
        targetParentId: String?,
        precedingId: String?,
        followingId: String?,
        updatedAt: Long
    ): Boolean {
        val tags = getActiveTagsSnapshot()
        val byId = tags.associateBy { it.id }
        val tag = byId[tagId] ?: return false
        var ancestor = targetParentId
        val visited = hashSetOf(tagId)
        while (ancestor != null) {
            if (!visited.add(ancestor)) return false
            val parent = byId[ancestor] ?: return false
            ancestor = parent.parentId
        }

        val siblings = tags.asSequence()
            .filter { it.parentId == targetParentId }
            .map { it.toDomain() }
            .sortedWith(TagTreeBuilder.siblingOrder)
            .map { it.id }
            .toList()
        val reordered = siblings.filterNot { it == tagId }.toMutableList()
        val target = when {
            precedingId != null -> reordered.indexOf(precedingId).takeIf { it >= 0 }?.plus(1) ?: return false
            followingId != null -> reordered.indexOf(followingId).takeIf { it >= 0 } ?: return false
            else -> reordered.size
        }
        reordered.add(target, tagId)
        val parentChanged = tag.parentId != targetParentId
        if (!parentChanged && reordered == siblings) return false
        if (parentChanged) moveTag(tagId, targetParentId, updatedAt)
        reordered.forEachIndexed { order, id ->
            if ((parentChanged && id == tagId) || byId.getValue(id).sortOrder != order) {
                updateTagSortOrder(id, order, updatedAt)
            }
        }
        if (parentChanged && targetParentId != null && byId[targetParentId]?.isExpanded == false) {
            updateTagExpanded(targetParentId, true, updatedAt)
        }
        return parentChanged
    }

    @Transaction
    suspend fun moveTagBetweenWithUndo(
        tagId: String,
        targetParentId: String?,
        precedingId: String?,
        followingId: String?,
        updatedAt: Long
    ): TagPlacementChange? {
        val beforeTags = getActiveTagsSnapshot()
        val tagName = beforeTags.firstOrNull { it.id == tagId }?.name ?: return null
        val beforeMap = beforeTags.associate { it.id to TagPlacement(it.parentId, it.sortOrder) }
        val parentChanged = moveTagBetween(tagId, targetParentId, precedingId, followingId, updatedAt)
        val afterMap = getActiveTagsSnapshot().associate { it.id to TagPlacement(it.parentId, it.sortOrder) }
        val changedIds = beforeMap.keys.filter { id ->
            afterMap[id] != null && beforeMap[id] != afterMap[id]
        }
        if (changedIds.isEmpty()) return null
        return TagPlacementChange(
            tagId = tagId,
            tagName = tagName,
            parentChanged = parentChanged,
            before = changedIds.associateWith { beforeMap.getValue(it) },
            after = changedIds.associateWith { afterMap.getValue(it) }
        )
    }

    @Transaction
    suspend fun undoTagPlacement(change: TagPlacementChange, updatedAt: Long): Boolean {
        val activeById = getActiveTagsSnapshot().associateBy { it.id }
        for ((id, previous) in change.before) {
            val current = activeById[id] ?: return false
            if (TagPlacement(current.parentId, current.sortOrder) != change.after[id]) {
                return false
            }
            if (previous.parentId != null && activeById[previous.parentId] == null) {
                return false
            }
        }
        val restoredParents = activeById.mapValues { (id, entity) ->
            change.before[id]?.parentId ?: entity.parentId
        }
        for (id in restoredParents.keys) {
            val visited = hashSetOf<String>()
            var cursor: String? = id
            while (cursor != null) {
                if (!visited.add(cursor)) return false
                cursor = restoredParents[cursor]
            }
        }
        for ((id, previous) in change.before) {
            moveTag(id, previous.parentId, updatedAt)
            updateTagSortOrder(id, previous.sortOrder, updatedAt)
        }
        return true
    }

    @Query("UPDATE tags SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :tagId")
    suspend fun softDeleteTag(tagId: String, updatedAt: Long)

    @Query("UPDATE tags SET isDeleted = 1, updatedAt = :updatedAt WHERE id IN (:tagIds)")
    suspend fun softDeleteTags(tagIds: List<String>, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun attachTagToTask(crossRef: TaskTagCrossRef)

    @Query("DELETE FROM task_tag_cross_ref WHERE taskId = :taskId AND tagId = :tagId")
    suspend fun detachTagFromTask(taskId: String, tagId: String)

    @Query(
        """
        SELECT tg.* FROM tags tg
        INNER JOIN task_tag_cross_ref ref ON tg.id = ref.tagId
        WHERE ref.taskId = :taskId AND tg.isDeleted = 0
        ORDER BY tg.name COLLATE NOCASE ASC
        """
    )
    fun observeTagsForTask(taskId: String): Flow<List<TagEntity>>

    @Transaction
    @Query(
        """
        WITH RECURSIVE tag_tree(id) AS (
            SELECT id FROM tags WHERE id = :tagId AND isDeleted = 0
            UNION ALL
            SELECT tg.id FROM tags tg
            INNER JOIN tag_tree tt ON tg.parentId = tt.id
            WHERE tg.isDeleted = 0
        )
        SELECT DISTINCT t.* FROM tasks t
        INNER JOIN task_tag_cross_ref ref ON t.id = ref.taskId
        INNER JOIN tag_tree tt ON ref.tagId = tt.id
        WHERE t.isDeleted = 0
        ORDER BY t.isCompleted ASC, t.sortOrder ASC, t.createdAt ASC
        """
    )
    fun observeTasksByTag(tagId: String): Flow<List<TaskWithTags>>

    @Query("SELECT * FROM tags ORDER BY createdAt ASC")
    suspend fun getAllTagsSnapshot(): List<TagEntity>

    @Query("SELECT * FROM task_tag_cross_ref")
    suspend fun getAllCrossRefsSnapshot(): List<TaskTagCrossRef>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTags(tags: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRefs(crossRefs: List<TaskTagCrossRef>)

    @Query("SELECT taskId FROM task_tag_cross_ref WHERE tagId = :tagId AND taskId IN (:taskIds)")
    suspend fun findTaskIdsWithTag(tagId: String, taskIds: List<String>): List<String>

    @Query("DELETE FROM task_tag_cross_ref WHERE tagId = :tagId AND taskId IN (:taskIds)")
    suspend fun detachTagFromTasks(tagId: String, taskIds: List<String>)

    @Transaction
    suspend fun tagEditableTasks(taskIds: List<String>, tagId: String) {
        val readOnly = batchReadOnlyIds()
        insertCrossRefs(taskIds.distinct().filterNot(readOnly::contains).map { TaskTagCrossRef(it, tagId) })
    }

    @Transaction
    suspend fun tagEditableTasksReturningAdded(taskIds: List<String>, tagId: String): List<String> {
        val readOnly = batchReadOnlyIds()
        val candidates = taskIds.distinct().filterNot(readOnly::contains)
        if (candidates.isEmpty()) return emptyList()
        val existing = findTaskIdsWithTag(tagId, candidates).toHashSet()
        val added = candidates.filterNot(existing::contains)
        if (added.isNotEmpty()) {
            insertCrossRefs(added.map { TaskTagCrossRef(it, tagId) })
        }
        return added
    }

    @Query("DELETE FROM task_tag_cross_ref")
    suspend fun clearAllCrossRefs()

    @Query("DELETE FROM tags")
    suspend fun clearAllTags()

    @Query("UPDATE tags SET isPlaceTag = :isPlaceTag, placeTriggerMode = :placeTriggerMode, updatedAt = :updatedAt WHERE id = :tagId AND isDeleted = 0")
    suspend fun updateTagPlaceConfig(tagId: String, isPlaceTag: Boolean, placeTriggerMode: String, updatedAt: Long)

    @Query("SELECT * FROM tag_places ORDER BY createdAt ASC")
    fun observeAllTagPlaces(): Flow<List<TagPlaceEntity>>

    @Query("SELECT * FROM tag_places ORDER BY createdAt ASC")
    suspend fun getAllTagPlacesSnapshot(): List<TagPlaceEntity>

    @Query(
        """
        SELECT tp.* FROM tag_places tp
        INNER JOIN tags tg ON tp.tagId = tg.id
        WHERE tg.isDeleted = 0 AND tg.isPlaceTag = 1 AND tp.isEnabled = 1
        ORDER BY tp.createdAt ASC
        """
    )
    suspend fun getActiveGeofencePlaces(): List<TagPlaceEntity>

    @Query("SELECT * FROM tag_places WHERE id = :placeId LIMIT 1")
    suspend fun getTagPlaceById(placeId: String): TagPlaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTagPlace(place: TagPlaceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTagPlaces(places: List<TagPlaceEntity>)

    @Query("DELETE FROM tag_places WHERE id = :placeId")
    suspend fun deleteTagPlace(placeId: String)

    @Query("DELETE FROM tag_places")
    suspend fun clearAllTagPlaces()

    @Query(
        """
        WITH RECURSIVE tag_tree(id) AS (
            SELECT id FROM tags WHERE id = :tagId AND isDeleted = 0
            UNION ALL
            SELECT tg.id FROM tags tg
            INNER JOIN tag_tree tt ON tg.parentId = tt.id
            WHERE tg.isDeleted = 0
        )
        SELECT DISTINCT t.* FROM tasks t
        INNER JOIN task_tag_cross_ref ref ON t.id = ref.taskId
        INNER JOIN tag_tree tt ON ref.tagId = tt.id
        WHERE t.isDeleted = 0 AND t.isCompleted = 0
        ORDER BY t.priority ASC, t.sortOrder ASC, t.createdAt ASC
        """
    )
    suspend fun getActiveIncompleteTasksForTagTree(tagId: String): List<TaskEntity>
}
