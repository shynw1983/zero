package com.zero.todo.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "synced_preferences")
data class SyncedPreferenceEntity(
    @PrimaryKey val id: String,
    val payload: String,
    val updatedAt: Long = System.currentTimeMillis()
)
