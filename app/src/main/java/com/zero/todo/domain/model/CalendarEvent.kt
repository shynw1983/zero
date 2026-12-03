package com.zero.todo.domain.model

enum class CalendarEventColor(
    val storageValue: String,
    val darkArgb: Long,
    val lightArgb: Long
) {
    ACCENT("ACCENT", 0xFF5D87B8, 0xFF476996),
    BLUE("BLUE", 0xFF60A5FA, 0xFF2563EB),
    SAGE("SAGE", 0xFF6EE7B7, 0xFF2E6F5E),
    AMBER("AMBER", 0xFFFBBF24, 0xFFB45309),
    CORAL("CORAL", 0xFFF87171, 0xFFC2410C),
    VIOLET("VIOLET", 0xFFA78BFA, 0xFF6D28D9);

    fun argb(isDarkTheme: Boolean): Long = if (isDarkTheme) darkArgb else lightArgb

    companion object {
        fun fromStorage(raw: String?): CalendarEventColor =
            entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) } ?: ACCENT
    }
}

data class CalendarEvent(
    val id: String,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean = false,
    val location: String = "",
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val notes: String = "",
    val url: String = "",
    val colorKey: String = CalendarEventColor.ACCENT.storageValue,
    val recurrenceRule: String? = null,
    val reminderMinutesBefore: Int? = 15,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)

data class CalendarEventDraft(
    val title: String = "",
    val startMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean = false,
    val location: String = "",
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val notes: String = "",
    val url: String = "",
    val colorKey: String = CalendarEventColor.ACCENT.storageValue,
    val recurrenceRule: String? = null,
    val reminderMinutesBefore: Int? = 15
)
