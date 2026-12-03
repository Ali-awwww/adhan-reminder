package com.adhanreminder.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmLogDao {
    @Query("SELECT * FROM alarm_log ORDER BY triggerAtMillis DESC, id DESC")
    fun observeAll(): Flow<List<AlarmLogEntry>>

    @Query("SELECT * FROM alarm_log ORDER BY triggerAtMillis DESC, id DESC")
    suspend fun getAll(): List<AlarmLogEntry>

    /**
     * القيد الفريد (requestCode, triggerAtMillis) يجعل الإدخال المكرر
     * للمنبه نفسه يُتجاهل (يعيد -1) بدل رمي استثناء.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: AlarmLogEntry): Long

    @Query("DELETE FROM alarm_log WHERE triggerAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM alarm_log")
    suspend fun deleteAll()
}
