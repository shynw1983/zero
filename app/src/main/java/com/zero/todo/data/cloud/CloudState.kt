package com.zero.todo.data.cloud

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "cloud_state")
data class CloudState(@PrimaryKey val name: String, val value: String)

private const val WEB_DAV_SCOPE = """SELECT CASE
    WHEN EXISTS (SELECT 1 FROM cloud_state WHERE name='session' AND value<>'')
     AND EXISTS (SELECT 1 FROM cloud_state WHERE name='nickname' AND value<>'')
    THEN (SELECT value FROM cloud_state WHERE name='account')
    WHEN :localOnly OR (NOT EXISTS (SELECT 1 FROM cloud_state WHERE name='account')
     AND EXISTS (SELECT 1 FROM cloud_state WHERE name='offline_mode' AND value='1')) THEN 'guest'
    END AS scope"""

@Dao
interface CloudStateDao {
    @Query("SELECT value FROM cloud_state WHERE name = :name")
    suspend fun get(name: String): String?

    @Query("SELECT value FROM cloud_state WHERE name='account' AND EXISTS (SELECT 1 FROM cloud_state WHERE name='session' AND value<>'') AND EXISTS (SELECT 1 FROM cloud_state WHERE name='nickname' AND value<>'')")
    suspend fun registeredAccount(): String?

    @Query(WEB_DAV_SCOPE)
    suspend fun webDavScope(localOnly: Boolean): String?

    @Query("SELECT scope AS name, COALESCE(value,'') AS value FROM (" + WEB_DAV_SCOPE +
        ") LEFT JOIN cloud_state ON cloud_state.name = 'webdav:' || scope WHERE scope IS NOT NULL")
    fun observeWebDav(localOnly: Boolean): kotlinx.coroutines.flow.Flow<CloudState?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(state: CloudState)

    @Query("DELETE FROM cloud_state WHERE name = :name")
    suspend fun remove(name: String)
}
