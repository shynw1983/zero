package com.zero.todo.data.cloud

import org.json.JSONArray
import org.json.JSONObject

internal val cloudTables = listOf(
    "folders", "tags", "tasks", "tagPlaces", "taskTagCrossRefs",
    "taskAttachments", "focusSessions", "calendarEvents",
    "taskFiles", "taskTemplates", "syncedPreferences", "taskComments"
)
internal fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun same(a: Any?, b: Any?) = when {
    a is Number && b is Number -> a.toDouble() == b.toDouble()
    else -> a == b
}

internal fun emptyWorkspace() = JSONObject().apply {
    put("app", "ZERO")
    put("schemaVersion", com.zero.todo.data.backup.ZeroBackupManager.CURRENT_SCHEMA_VERSION)
    cloudTables.forEach { put(it, JSONArray()) }
}

internal fun materialize(rows: JSONArray) = emptyWorkspace().apply {
    rows.objects().forEach { getJSONArray(it.getString("kind")).put(it.getJSONObject("body")) }
}

private fun id(kind: String, row: JSONObject): String = when (kind) {
    "taskAttachments" -> row.getString("taskId")
    "taskTagCrossRefs" -> row.getString("taskId").let { "${it.toByteArray().size}:$it" } + row.getString("tagId")
    else -> row.getString("id")
}

private fun JSONObject.syncRows(kind: String): List<JSONObject> {
    val schema = optInt("schemaVersion", com.zero.todo.data.backup.ZeroBackupManager.CURRENT_SCHEMA_VERSION)
    if (kind == "calendarEvents" && !has(kind) && schema in 1..7) return emptyList()
    if (kind in setOf("taskFiles", "taskTemplates", "syncedPreferences", "taskComments") && !has(kind) && schema in 1..9) {
        return emptyList()
    }
    return getJSONArray(kind).objects()
}

internal fun changesSince(backup: JSONObject, baseline: JSONObject?): JSONArray {
    val changes = JSONArray()
    val remote = baseline?.getJSONArray("rows")?.objects().orEmpty().groupBy { it.getString("kind") }
    for (kind in cloudTables) {
        val original = remote[kind].orEmpty().associateBy { it.getString("id") }
        val before = baseline?.getJSONObject("local")?.syncRows(kind).orEmpty().associateBy { id(kind, it) }
        val after = backup.syncRows(kind).associateBy { id(kind, it) }
        val visited = mutableSetOf<String>()
        fun compare(key: String) {
            if (!visited.add(key)) return
            val old = before[key]
            val new = after[key]
            if (kind == "tasks" && new != null && !new.isNull("parentTaskId")) {
                new.getString("parentTaskId").takeIf(after::containsKey)?.let(::compare)
            }
            val record = original[key]
            var edited: Any = new ?: JSONObject.NULL
            if (old != null && new != null) {
                val fields = (old.keys().asSequence() + new.keys().asSequence()).toSet()
                    .filterNot { same(old.opt(it), new.opt(it)) }
                if (fields.isEmpty()) return
                if (record != null) edited = JSONObject(record.getJSONObject("body").toString()).apply {
                    fields.forEach { put(it, new.opt(it)) }
                }
            }
            changes.put(JSONObject().put("kind", kind).put("id", key)
                .put("project", record?.opt("project") ?: JSONObject.NULL)
                .put("before", record?.opt("body") ?: JSONObject.NULL).put("after", edited))
        }
        (before.keys + after.keys).forEach(::compare)
    }
    return changes
}
