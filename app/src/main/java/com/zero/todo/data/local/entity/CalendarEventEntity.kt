package com.zero.todo.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "calendar_events",
    indices = [Index("startMillis")]
)
data class CalendarEventEntity(
    @PrimaryKey val id: String,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val isAllDay: Boolean = false,
    val location: String = "",
    val locationLatitude: Double? = null,
    val locationLongitude: Double? = null,
    val notes: String = "",
    val url: String = "",
    val colorKey: String = "ACCENT",
    val recurrenceRule: String? = null,
    val reminderMinutesBefore: Int? = 15,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isDeleted: Boolean = false
)
