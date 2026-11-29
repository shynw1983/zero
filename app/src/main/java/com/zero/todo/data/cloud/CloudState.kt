package com.zero.todo.data.cloud

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "cloud_state")
data class CloudState(@PrimaryKey val name: String, val value: String)

@Dao
interface CloudStateDao {
    @Query("SELECT value FROM cloud_state WHERE name = :name")
    suspend fun get(name: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(state: CloudState)

    @Query("DELETE FROM cloud_state WHERE name = :name")
    suspend fun remove(name: String)
}
