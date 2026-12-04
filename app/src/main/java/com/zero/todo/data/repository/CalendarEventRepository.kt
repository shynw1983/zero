package com.zero.todo.data.repository

import com.zero.todo.domain.model.CalendarEvent
import kotlinx.coroutines.flow.Flow

interface CalendarEventRepository {
    fun observeActiveEvents(): Flow<List<CalendarEvent>>
    suspend fun getEventById(id: String): CalendarEvent?
    suspend fun saveEvent(event: CalendarEvent): CalendarEvent
    suspend fun deleteEvent(id: String): CalendarEvent?
    suspend fun moveToDevice(event: CalendarEvent, writeDestination: suspend () -> Unit)
    suspend fun restoreEvent(event: CalendarEvent)
}
