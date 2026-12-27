package com.infinitealarm.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AlarmDao {

    @Query("SELECT * FROM alarms ORDER BY hour ASC, minute ASC, id ASC")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT DISTINCT groupName FROM alarms ORDER BY groupName ASC")
    fun observeDistinctGroups(): Flow<List<String>>

    @Query("SELECT * FROM alarms WHERE isEnabled = 1 ORDER BY hour ASC, minute ASC, id ASC")
    suspend fun getEnabledAlarms(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun getById(id: Long): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<AlarmEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alarm: AlarmEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(alarms: List<AlarmEntity>): List<Long>

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Update
    suspend fun updateAll(alarms: List<AlarmEntity>)

    @Query("UPDATE alarms SET isEnabled = :isEnabled, snoozeUntilMillis = NULL, oneTimeTriggerMillis = NULL WHERE id IN (:ids)")
    suspend fun updateEnabledByIds(ids: List<Long>, isEnabled: Boolean)

    @Query("UPDATE alarms SET snoozeUntilMillis = :snoozeUntilMillis WHERE id IN (:ids)")
    suspend fun updateSnoozeByIds(ids: List<Long>, snoozeUntilMillis: Long?)

    @Query("UPDATE alarms SET isEnabled = 1, snoozeUntilMillis = :snoozeUntilMillis WHERE id IN (:ids)")
    suspend fun enableAndSnoozeByIds(ids: List<Long>, snoozeUntilMillis: Long)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM alarms WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
