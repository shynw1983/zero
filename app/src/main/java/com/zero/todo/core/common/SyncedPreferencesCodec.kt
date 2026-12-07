package com.zero.todo.core.common

import com.zero.todo.core.designsystem.ZeroAccent
import com.zero.todo.data.preferences.SavedVaultFilterView
import com.zero.todo.data.preferences.UserPreferences
import com.zero.todo.domain.model.CalendarWeekStart
import com.zero.todo.domain.model.ExecuteTheme
import org.json.JSONArray
import org.json.JSONObject

internal data class DecodedSyncedPrefs(
    val weekStart: CalendarWeekStart? = null,
    val allDayReminderMinutes: Int? = null,
    val dailyCapacityMinutes: Int? = null,
    val hideCompletedTasks: Boolean? = null,
    val isDarkTheme: Boolean? = null,
    val accent: ZeroAccent? = null,
    val executeTheme: ExecuteTheme? = null
)

internal object SyncedPreferencesCodec {
    const val KEY_PREFS = "prefs"
    const val KEY_FILTERS = "filters"
    const val KEY_INSTALLMENTS = "installments"

    fun encodePrefs(prefs: UserPreferences): String = JSONObject()
        .put("weekStart", prefs.calendarWeekStart.name.lowercase())
        .put("allDayReminderMinutes", prefs.notifications.defaultAllDayReminderMinutes)
        .put("dailyCapacityMinutes", prefs.dailyCapacityMinutes)
        .put("hideCompletedTasks", prefs.hideCompletedTasks)
        .put("isDarkTheme", prefs.isDarkTheme)
        .put("accent", prefs.accent.name)
        .put("executeTheme", prefs.executeTheme.name)
        .toString()

    fun decodePrefs(json: String): DecodedSyncedPrefs? = runCatching {
        val obj = JSONObject(json)
        val weekStart = when (obj.optString("weekStart").trim().lowercase()) {
            "sunday" -> CalendarWeekStart.SUNDAY
            "saturday" -> CalendarWeekStart.SATURDAY
            "monday" -> CalendarWeekStart.MONDAY
            else -> null
        }
        val allDay = if (obj.has("allDayReminderMinutes") && !obj.isNull("allDayReminderMinutes")) {
            obj.optInt("allDayReminderMinutes", -1).takeIf { it in 0..1439 }
        } else null
        val capacity = if (obj.has("dailyCapacityMinutes") && !obj.isNull("dailyCapacityMinutes")) {
            obj.optInt("dailyCapacityMinutes", -1).takeIf { it in 60..720 }
        } else null
        val hideDone = if (obj.has("hideCompletedTasks") && !obj.isNull("hideCompletedTasks")) {
            obj.optBoolean("hideCompletedTasks")
        } else null
        val isDark = if (obj.has("isDarkTheme") && !obj.isNull("isDarkTheme")) {
            obj.optBoolean("isDarkTheme")
        } else null
        val accent = obj.optString("accent").takeIf { it.isNotBlank() }?.let { ZeroAccent.fromStorage(it) }
        val execute = obj.optString("executeTheme").takeIf { it.isNotBlank() }?.let { ExecuteTheme.fromStorage(it) }
        DecodedSyncedPrefs(
            weekStart = weekStart,
            allDayReminderMinutes = allDay,
            dailyCapacityMinutes = capacity,
            hideCompletedTasks = hideDone,
            isDarkTheme = isDark,
            accent = accent,
            executeTheme = execute
        )
    }.getOrNull()

    fun encodeFilters(views: List<SavedVaultFilterView>): String {
        val array = JSONArray()
        views.forEach { view ->
            val obj = JSONObject()
                .put("id", view.id)
                .put("name", view.name)
                .put("filter", view.filterJson)
            runCatching {
                val f = JSONObject(view.filterJson)
                val status = when (f.optString("status")) {
                    "OPEN" -> "open"
                    "COMPLETE" -> "done"
                    else -> ""
                }
                val date = when (f.optString("date")) {
                    "TODAY" -> "today"
                    "WEEK" -> "week"
                    "OVERDUE" -> "late"
                    "NO_DATE" -> "none"
                    else -> ""
                }
                val web = JSONObject().put("status", status).put("date", date)
                    .put("assigned", f.optBoolean("assignedToMe"))
                if (f.has("webPriority")) web.put("priority", f.get("webPriority"))
                if (f.has("webSort")) obj.put("sort", f.get("webSort"))
                obj.put("webFilters", web)
            }
            array.put(obj)
        }
        return array.toString()
    }

    fun decodeFilters(json: String): List<SavedVaultFilterView>? = runCatching {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { idx ->
            val obj = array.optJSONObject(idx) ?: return@mapNotNull null
            val id = obj.optString("id").ifBlank { "view_$idx" }
            val name = obj.optString("name")
            val native = obj.optString("filter").takeIf { it.isNotBlank() && it != "null" }
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
            val web = obj.optJSONObject("webFilters") ?: obj.optJSONObject("filters")
            if (native == null && web == null) return@mapNotNull null
            val filter = native ?: JSONObject().put("status", "ALL").put("date", "ALL")
                .put("tags", JSONArray()).put("current", true)
            if (web != null) {
                if (web.has("status")) filter.put("status", when (web.optString("status")) {
                    "open" -> "OPEN"
                    "done", "complete" -> "COMPLETE"
                    else -> "ALL"
                })
                if (web.has("date")) filter.put("date", when (web.optString("date")) {
                    "today" -> "TODAY"
                    "week" -> "WEEK"
                    "late", "overdue" -> "OVERDUE"
                    "none" -> "NO_DATE"
                    else -> "ALL"
                })
                if (web.has("assigned") && (web.optBoolean("assigned") || filter.has("assignedToMe")))
                    filter.put("assignedToMe", web.optBoolean("assigned"))
                if (web.has("priority")) filter.put("webPriority", web.get("priority"))
            }
            if (obj.has("sort")) filter.put("webSort", obj.get("sort"))
            SavedVaultFilterView(id = id, name = name, filterJson = filter.toString())
        }
    }.getOrNull()

    fun encodeInstallmentsForAccount(prefs: android.content.SharedPreferences, account: String): String {
        val root = JSONObject()
        for ((key, raw) in prefs.all) {
            val arr = runCatching { JSONArray(key) }.getOrNull() ?: continue
            if (arr.length() != 3 || arr.optString(0) != account) continue
            val parentId = if (arr.isNull(1)) JSONObject.NULL else arr.optString(1)
            val folderId = if (arr.isNull(2)) JSONObject.NULL else arr.optString(2)
            val webScope = JSONArray().put(parentId).put(folderId).toString()
            val set = (raw as? Set<*>)?.mapNotNull { it as? String } ?: continue
            val entries = JSONArray()
            set.forEach { entryRaw ->
                runCatching {
                    val item = JSONArray(entryRaw)
                    if (item.length() == 4) {
                        entries.put(
                            JSONObject()
                                .put("template", item.getString(0))
                                .put("year", item.getInt(1))
                                .put("period", item.getInt(2))
                                .put("total", item.getInt(3))
                        )
                    }
                }
            }
            if (entries.length() > 0) root.put(webScope, entries)
        }
        return root.toString()
    }

    fun applyInstallmentsForAccount(prefs: android.content.SharedPreferences, account: String, json: String) {
        val obj = runCatching { JSONObject(json) }.getOrNull() ?: return
        val editor = prefs.edit()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val webScope = keys.next()
            val scopeArr = runCatching { JSONArray(webScope) }.getOrNull() ?: continue
            if (scopeArr.length() != 2) continue
            val parentId = if (scopeArr.isNull(0)) JSONObject.NULL else scopeArr.optString(0)
            val folderId = if (scopeArr.isNull(1)) JSONObject.NULL else scopeArr.optString(1)
            val androidScope = JSONArray().put(account).put(parentId).put(folderId).toString()
            val arr = obj.optJSONArray(webScope) ?: continue
            val encoded = (0 until arr.length()).mapNotNull { i ->
                val rule = arr.optJSONObject(i) ?: return@mapNotNull null
                val tpl = rule.optString("template").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                JSONArray(listOf(tpl, rule.optInt("year", 0), rule.optInt("period", -1), rule.optInt("total", 0))).toString()
            }.toSet()
            if (encoded.isNotEmpty()) editor.putStringSet(androidScope, encoded)
        }
        editor.apply()
    }
}
