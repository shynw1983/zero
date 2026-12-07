package com.zero.todo.core.common

import com.zero.todo.domain.model.TaskItem
import com.zero.todo.domain.model.TaskPriority
import com.zero.todo.domain.model.TaskTemplate
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

internal data class TemplateNodeSpec(
    val ref: String,
    val parentRef: String?,
    val title: String,
    val description: String,
    val priority: TaskPriority,
    val firstStep: String?,
    val estimatedMinutes: Int?,
    val dueOffsetDays: Int?,
    val planOffsetDays: Int?,
    val recurrenceRule: String?,
    val tagNames: List<String>
)

internal data class InstantiatedTemplateTask(
    val id: String,
    val parentTaskId: String?,
    val folderId: String?,
    val title: String,
    val description: String,
    val priority: TaskPriority,
    val dueDateMillis: Long?,
    val isAllDay: Boolean,
    val plannedDate: LocalDate?,
    val firstStep: String?,
    val estimatedMinutes: Int?,
    val recurrenceRule: String?,
    val tagNames: List<String>
)

internal object TaskTemplateBuilder {
    private val CHECKED_PREFIX = Regex("""^(\s*[-*]\s+)\[[xX]\](\s+.*)$""")

    fun fromSubtree(
        rootTask: TaskItem,
        descendants: List<TaskItem>,
        templateName: String = rootTask.title,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TaskTemplate {
        val byParent = descendants.groupBy { it.parentTaskId }
        val ordered = mutableListOf<TaskItem>()
        fun collect(node: TaskItem) {
            ordered.add(node)
            byParent[node.id].orEmpty().forEach(::collect)
        }
        collect(rootTask)

        val refMap = ordered.mapIndexed { index, item -> item.id to index.toString() }.toMap()
        fun planDay(task: TaskItem) = task.plannedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        fun dueDay(task: TaskItem) = task.dueDate?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
        val anchorDate = planDay(rootTask) ?: dueDay(rootTask)
            ?: ordered.asSequence().flatMap { listOfNotNull(planDay(it), dueDay(it)) }.minOrNull()

        val array = JSONArray()
        ordered.forEach { node ->
            val ref = refMap.getValue(node.id)
            val parentRef = if (node.id == rootTask.id) null else node.parentTaskId?.let(refMap::get)
            val dueDate = dueDay(node)
            val dueOffset = if (anchorDate != null && dueDate != null) {
                ChronoUnit.DAYS.between(anchorDate, dueDate).toInt()
            } else null
            val nodePlanDate = planDay(node)
            val planOffset = if (anchorDate != null && nodePlanDate != null) {
                ChronoUnit.DAYS.between(anchorDate, nodePlanDate).toInt()
            } else null

            val cleanDesc = resetChecklistState(node.description)
            val obj = JSONObject()
                .put("ref", ref)
                .put("parentRef", parentRef ?: JSONObject.NULL)
                .put("title", node.title)
                .put("description", cleanDesc)
                .put("priority", node.priority.value)
                .put("firstStep", node.firstStep ?: JSONObject.NULL)
                .put("estimatedMinutes", node.estimatedMinutes ?: JSONObject.NULL)
                .put("dueOffsetDays", dueOffset ?: JSONObject.NULL)
                .put("planOffsetDays", planOffset ?: JSONObject.NULL)
                .put("recurrenceRule", node.recurrenceRule ?: JSONObject.NULL)
                .put("tags", JSONArray(node.tags.map { it.name }))
            array.put(obj)
        }
        val now = System.currentTimeMillis()
        return TaskTemplate(
            id = UUID.randomUUID().toString(),
            name = templateName.trim().ifBlank { rootTask.title },
            description = rootTask.description.lines().firstOrNull { !it.trimStart().startsWith("- [") }.orEmpty().take(120),
            itemsJson = array.toString(),
            createdAt = now,
            updatedAt = now,
            isDeleted = false
        )
    }

    fun parseSpecs(itemsJson: String): List<TemplateNodeSpec> = runCatching {
        val arr = JSONArray(itemsJson)
        (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = obj.optString("title").trim()
            if (title.isEmpty()) return@mapNotNull null
            val tagsArr = obj.optJSONArray("tags")
            val tags = buildList {
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        tagsArr.optString(t).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
            }
            TemplateNodeSpec(
                ref = obj.optString("ref").ifBlank { i.toString() },
                parentRef = obj.optString("parentRef").takeIf { !obj.isNull("parentRef") && it.isNotBlank() },
                title = title,
                description = obj.optString("description"),
                priority = TaskPriority.fromInt(obj.optInt("priority", TaskPriority.NONE.value)),
                firstStep = obj.optString("firstStep").takeIf { !obj.isNull("firstStep") && it.isNotBlank() },
                estimatedMinutes = if (obj.has("estimatedMinutes") && !obj.isNull("estimatedMinutes")) {
                    obj.optInt("estimatedMinutes").takeIf { it > 0 }
                } else null,
                dueOffsetDays = if (obj.has("dueOffsetDays") && !obj.isNull("dueOffsetDays")) {
                    obj.optInt("dueOffsetDays")
                } else null,
                planOffsetDays = if (obj.has("planOffsetDays") && !obj.isNull("planOffsetDays")) {
                    obj.optInt("planOffsetDays")
                } else null,
                recurrenceRule = obj.optString("recurrenceRule").takeIf { !obj.isNull("recurrenceRule") && it.isNotBlank() },
                tagNames = tags
            )
        }
    }.getOrDefault(emptyList())

    fun instantiate(
        template: TaskTemplate,
        startDate: LocalDate,
        folderId: String?,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<InstantiatedTemplateTask> {
        val specs = parseSpecs(template.itemsJson)
        if (specs.isEmpty()) return emptyList()
        val idsByRef = specs.associate { it.ref to UUID.randomUUID().toString() }
        return specs.map { spec ->
            val dueMillis = spec.dueOffsetDays?.let { offset ->
                ZeroDateFormatter.startOfDayMillis(startDate.plusDays(offset.toLong()), zoneId)
            }
            val plannedDate = spec.planOffsetDays?.let { offset ->
                startDate.plusDays(offset.toLong())
            }
            InstantiatedTemplateTask(
                id = idsByRef.getValue(spec.ref),
                parentTaskId = spec.parentRef?.let(idsByRef::get),
                folderId = folderId,
                title = spec.title,
                description = resetChecklistState(spec.description),
                priority = spec.priority,
                dueDateMillis = dueMillis,
                isAllDay = true,
                plannedDate = plannedDate,
                firstStep = spec.firstStep,
                estimatedMinutes = spec.estimatedMinutes,
                recurrenceRule = spec.recurrenceRule,
                tagNames = spec.tagNames
            )
        }
    }

    internal fun resetChecklistState(markdown: String): String {
        if (markdown.isEmpty()) return ""
        return markdown.lines().joinToString("\n") { line ->
            CHECKED_PREFIX.replace(line) { m -> "${m.groupValues[1]}[ ]${m.groupValues[2]}" }
        }
    }
}
