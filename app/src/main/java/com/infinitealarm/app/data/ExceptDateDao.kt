package com.infinitealarm.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ExceptDateDao {

    @Query("SELECT * FROM except_dates ORDER BY dateEpochDay ASC, id ASC")
    fun observeAll(): Flow<List<ExceptDateEntity>>

    @Query("SELECT * FROM except_dates ORDER BY dateEpochDay ASC, id ASC")
    suspend fun getAll(): List<ExceptDateEntity>

    @Query("SELECT * FROM except_dates WHERE scopeType = :scopeType AND ((:scopeTarget IS NULL AND scopeTarget IS NULL) OR scopeTarget = :scopeTarget) ORDER BY dateEpochDay ASC")
    fun observeByScope(scopeType: String, scopeTarget: String?): Flow<List<ExceptDateEntity>>

    @Query("SELECT * FROM except_dates WHERE dateEpochDay = :dateEpochDay AND scopeType = 'GLOBAL' AND scopeTarget IS NULL LIMIT 1")
    suspend fun findGlobalByEpochDay(dateEpochDay: Long): ExceptDateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(exceptDate: ExceptDateEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(exceptDates: List<ExceptDateEntity>): List<Long>

    @Query("DELETE FROM except_dates WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM except_dates WHERE dateEpochDay = :dateEpochDay AND scopeType = 'GLOBAL' AND scopeTarget IS NULL")
    suspend fun deleteGlobalByEpochDay(dateEpochDay: Long)

    @Query("DELETE FROM except_dates WHERE scopeType = 'ALARM' AND scopeTarget = :alarmIdTarget")
    suspend fun deleteForAlarm(alarmIdTarget: String)

    @Query("DELETE FROM except_dates WHERE dateEpochDay < :todayEpochDay")
    suspend fun deletePastDates(todayEpochDay: Long): Int
}
