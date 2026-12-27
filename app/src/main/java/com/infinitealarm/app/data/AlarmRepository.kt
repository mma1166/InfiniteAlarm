package com.infinitealarm.app.data

import com.infinitealarm.app.engine.AlarmScheduler
import com.infinitealarm.app.engine.DayOfWeekMask
import com.infinitealarm.app.engine.NextTriggerCalculator
import kotlinx.coroutines.flow.Flow
import java.time.ZonedDateTime

class AlarmRepository(
    private val alarmDao: AlarmDao,
    private val exceptDateDao: ExceptDateDao,
    private val alarmScheduler: AlarmScheduler
) {

    private fun prepareForStorage(
        alarm: AlarmEntity,
        allExceptDates: List<ExceptDateEntity>,
        now: ZonedDateTime
    ): AlarmEntity {
        if (!alarm.isEnabled || alarm.repeatDaysMask != DayOfWeekMask.NONE) {
            return alarm.copy(oneTimeTriggerMillis = null)
        }
        val exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(alarm, allExceptDates)
        val triggerMillis = NextTriggerCalculator.calculateNextTriggerMillis(
            alarm = alarm.copy(oneTimeTriggerMillis = null),
            exceptDates = exceptDates,
            now = now
        )
        return alarm.copy(oneTimeTriggerMillis = triggerMillis)
    }

    fun observeAllAlarms(): Flow<List<AlarmEntity>> = alarmDao.observeAll()

    fun observeDistinctGroups(): Flow<List<String>> = alarmDao.observeDistinctGroups()

    fun observeAllExceptDates(): Flow<List<ExceptDateEntity>> = exceptDateDao.observeAll()

    fun observeExceptDatesByScope(scopeType: String, scopeTarget: String?): Flow<List<ExceptDateEntity>> =
        exceptDateDao.observeByScope(scopeType, scopeTarget)

    suspend fun getAlarmById(id: Long): AlarmEntity? = alarmDao.getById(id)

    suspend fun getAlarmsByIds(ids: List<Long>): List<AlarmEntity> = alarmDao.getByIds(ids)

    suspend fun getEnabledAlarms(): List<AlarmEntity> = alarmDao.getEnabledAlarms()

    suspend fun getAllExceptDates(): List<ExceptDateEntity> = exceptDateDao.getAll()

    suspend fun insertAlarm(alarm: AlarmEntity): Long {
        val prepared = prepareForStorage(alarm, exceptDateDao.getAll(), ZonedDateTime.now())
        val id = alarmDao.insert(prepared)
        alarmScheduler.scheduleNext()
        return id
    }

    suspend fun insertAlarms(alarms: List<AlarmEntity>): List<Long> {
        val allExceptDates = exceptDateDao.getAll()
        val now = ZonedDateTime.now()
        val prepared = alarms.map { prepareForStorage(it, allExceptDates, now) }
        val ids = alarmDao.insertAll(prepared)
        alarmScheduler.scheduleNext()
        return ids
    }

    suspend fun updateAlarm(alarm: AlarmEntity) {
        val prepared = prepareForStorage(alarm, exceptDateDao.getAll(), ZonedDateTime.now())
        alarmDao.update(prepared)
        alarmScheduler.scheduleNext()
    }

    suspend fun setAlarmsEnabled(ids: List<Long>, isEnabled: Boolean) {
        if (ids.isEmpty()) return
        if (!isEnabled) {
            alarmDao.updateEnabledByIds(ids, false)
        } else {
            val allExceptDates = exceptDateDao.getAll()
            val now = ZonedDateTime.now()
            val updated = alarmDao.getByIds(ids).map { alarm ->
                prepareForStorage(
                    alarm = alarm.copy(isEnabled = true, snoozeUntilMillis = null),
                    allExceptDates = allExceptDates,
                    now = now
                )
            }
            if (updated.isNotEmpty()) {
                alarmDao.updateAll(updated)
            }
        }
        alarmScheduler.scheduleNext()
    }

    suspend fun deleteAlarm(id: Long) {
        alarmDao.deleteById(id)
        exceptDateDao.deleteForAlarm(id.toString())
        alarmScheduler.scheduleNext()
    }

    suspend fun deleteAlarms(ids: List<Long>) {
        if (ids.isEmpty()) return
        alarmDao.deleteByIds(ids)
        ids.forEach { exceptDateDao.deleteForAlarm(it.toString()) }
        alarmScheduler.scheduleNext()
    }

    suspend fun snoozeAlarms(ids: List<Long>, snoozeUntilMillis: Long) {
        if (ids.isEmpty()) return
        alarmDao.enableAndSnoozeByIds(ids, snoozeUntilMillis)
        alarmScheduler.scheduleNext()
    }

    suspend fun dismissAlarms(ids: List<Long>) {
        if (ids.isEmpty()) return
        val alarms = alarmDao.getByIds(ids)
        for (alarm in alarms) {
            if (alarm.repeatDaysMask == 0) {
                if (alarm.autoDeleteAfterRing) {
                    alarmDao.deleteById(alarm.id)
                    exceptDateDao.deleteForAlarm(alarm.id.toString())
                } else {
                    alarmDao.update(
                        alarm.copy(
                            isEnabled = false,
                            snoozeUntilMillis = null,
                            oneTimeTriggerMillis = null
                        )
                    )
                }
            } else if (alarm.snoozeUntilMillis != null) {
                alarmDao.update(alarm.copy(snoozeUntilMillis = null))
            }
        }
        alarmScheduler.scheduleNext()
    }

    suspend fun clearSnoozeAndReschedule(ids: List<Long>) {
        if (ids.isEmpty()) return
        alarmDao.updateSnoozeByIds(ids, null)
        alarmScheduler.scheduleNext()
    }

    suspend fun addExceptDate(exceptDate: ExceptDateEntity): Long {
        val id = if (exceptDate.scopeType == ExceptDateEntity.SCOPE_GLOBAL && exceptDate.scopeTarget == null) {
            val existing = exceptDateDao.findGlobalByEpochDay(exceptDate.dateEpochDay)
            if (existing != null) {
                exceptDateDao.insert(exceptDate.copy(id = existing.id))
            } else {
                exceptDateDao.insert(exceptDate)
            }
        } else {
            exceptDateDao.insert(exceptDate)
        }
        alarmScheduler.scheduleNext()
        return id
    }

    suspend fun addExceptDates(exceptDates: List<ExceptDateEntity>) {
        exceptDates.forEach { exceptDate ->
            if (exceptDate.scopeType == ExceptDateEntity.SCOPE_GLOBAL && exceptDate.scopeTarget == null) {
                val existing = exceptDateDao.findGlobalByEpochDay(exceptDate.dateEpochDay)
                if (existing != null) {
                    exceptDateDao.insert(exceptDate.copy(id = existing.id))
                } else {
                    exceptDateDao.insert(exceptDate)
                }
            } else {
                exceptDateDao.insert(exceptDate)
            }
        }
        alarmScheduler.scheduleNext()
    }

    suspend fun deleteExceptDate(id: Long) {
        exceptDateDao.deleteById(id)
        alarmScheduler.scheduleNext()
    }

    suspend fun clearPastExceptDates(todayEpochDay: Long): Int {
        val deleted = exceptDateDao.deletePastDates(todayEpochDay)
        if (deleted > 0) {
            alarmScheduler.scheduleNext()
        }
        return deleted
    }

    suspend fun reschedule() {
        alarmScheduler.scheduleNext()
    }
}
