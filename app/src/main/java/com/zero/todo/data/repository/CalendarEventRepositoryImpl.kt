package com.zero.todo.data.repository

import androidx.room.withTransaction
import com.zero.todo.data.local.ZeroDatabase
import com.zero.todo.domain.model.CalendarEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarEventRepositoryImpl @Inject constructor(
    private val database: ZeroDatabase
) : CalendarEventRepository {

    private val calendarEventDao = database.calendarEventDao()

    override fun observeActiveEvents(): Flow<List<CalendarEvent>> =
        calendarEventDao.observeActiveEvents().map { list -> list.map { it.toDomain() } }

    override suspend fun getEventById(id: String): CalendarEvent? =
        calendarEventDao.getEventById(id)?.toDomain()

    override suspend fun saveEvent(event: CalendarEvent): CalendarEvent {
        val now = System.currentTimeMillis()
        val id = event.id.ifBlank { UUID.randomUUID().toString() }
        val existing = calendarEventDao.getEventById(id)
        val createdAt = existing?.createdAt ?: event.createdAt.takeIf { it > 0L } ?: now
        val sanitized = event.copy(
            id = id,
            title = event.title.trim(),
            endMillis = maxOf(event.startMillis, event.endMillis),
            location = event.location.trim(),
            notes = event.notes.trim(),
            url = event.url.trim(),
            createdAt = createdAt,
            updatedAt = now,
            isDeleted = false
        )
        calendarEventDao.upsertEvent(sanitized.toEntity())
        return sanitized
    }

    override suspend fun deleteEvent(id: String): CalendarEvent? {
        val existing = calendarEventDao.getEventById(id)?.toDomain() ?: return null
        calendarEventDao.softDeleteEvent(id, System.currentTimeMillis())
        return existing
    }

    override suspend fun moveToDevice(event: CalendarEvent, writeDestination: suspend () -> Unit) {
        val current = getEventById(event.id)
        check(current == event && !event.isDeleted) { "Calendar event changed while editing" }
        writeDestination()
        database.withTransaction {
            val latest = getEventById(event.id)
            check(latest == event && !event.isDeleted) { "Calendar event changed while editing" }
            calendarEventDao.softDeleteEvent(event.id, maxOf(System.currentTimeMillis(), event.updatedAt + 1))
        }
    }

    override suspend fun restoreEvent(event: CalendarEvent) {
        val restored = event.copy(isDeleted = false, updatedAt = System.currentTimeMillis())
        calendarEventDao.upsertEvent(restored.toEntity())
    }
}
