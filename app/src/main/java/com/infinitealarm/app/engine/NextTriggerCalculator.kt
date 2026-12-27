package com.infinitealarm.app.engine

import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.ExceptDateEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

data class NextTriggerBatch(
    val triggerMillis: Long,
    val alarmIds: List<Long>
)

object NextTriggerCalculator {

    private const val MAX_LOOKAHEAD_DAYS = 366

    fun isExpiredOneTimeAlarm(alarm: AlarmEntity, nowMillis: Long): Boolean =
        alarm.isEnabled &&
            alarm.repeatDaysMask == DayOfWeekMask.NONE &&
            alarm.oneTimeTriggerMillis != null &&
            alarm.oneTimeTriggerMillis <= nowMillis

    fun calculateNextTriggerMillis(
        alarm: AlarmEntity,
        exceptDates: Set<LocalDate>,
        now: ZonedDateTime
    ): Long? {
        if (!alarm.isEnabled) return null

        val nowMillis = now.toInstant().toEpochMilli()

        if (alarm.repeatDaysMask == DayOfWeekMask.NONE && alarm.oneTimeTriggerMillis != null) {
            if (alarm.oneTimeTriggerMillis <= nowMillis) return null
            val targetDate = ZonedDateTime.ofInstant(
                Instant.ofEpochMilli(alarm.oneTimeTriggerMillis),
                now.zone
            ).toLocalDate()
            if (targetDate !in exceptDates) {
                return alarm.oneTimeTriggerMillis
            }
        }

        val targetTime = LocalTime.of(alarm.hour, alarm.minute, 0, 0)
        val startDate = now.toLocalDate()

        for (dayOffset in 0..MAX_LOOKAHEAD_DAYS) {
            val candidateDate = startDate.plusDays(dayOffset.toLong())
            val candidateMillis = ZonedDateTime.of(candidateDate, targetTime, now.zone)
                .toInstant()
                .toEpochMilli()

            if (candidateMillis <= nowMillis) continue
            if (candidateDate in exceptDates) continue

            if (alarm.repeatDaysMask == DayOfWeekMask.NONE) {
                return candidateMillis
            }

            if (DayOfWeekMask.matches(alarm.repeatDaysMask, candidateDate.dayOfWeek)) {
                return candidateMillis
            }
        }
        return null
    }

    fun resolveExceptDatesForAlarm(
        alarm: AlarmEntity,
        allExceptDates: List<ExceptDateEntity>
    ): Set<LocalDate> {
        val alarmIdStr = alarm.id.toString()
        val result = HashSet<LocalDate>()
        for (entry in allExceptDates) {
            val matches = when (entry.scopeType) {
                ExceptDateEntity.SCOPE_GLOBAL -> true
                ExceptDateEntity.SCOPE_GROUP -> entry.scopeTarget == alarm.groupName
                ExceptDateEntity.SCOPE_ALARM -> entry.scopeTarget == alarmIdStr
                else -> false
            }
            if (matches) {
                result.add(LocalDate.ofEpochDay(entry.dateEpochDay))
            }
        }
        return result
    }

    fun findEarliestNextTrigger(
        alarms: List<AlarmEntity>,
        allExceptDates: List<ExceptDateEntity>,
        now: ZonedDateTime
    ): NextTriggerBatch? {
        var earliestMillis: Long? = null
        val matchingIds = mutableListOf<Long>()

        for (alarm in alarms) {
            if (!alarm.isEnabled) continue
            val exceptDates = resolveExceptDatesForAlarm(alarm, allExceptDates)
            val triggerMillis = calculateNextTriggerMillis(alarm, exceptDates, now) ?: continue

            when {
                earliestMillis == null || triggerMillis < earliestMillis -> {
                    earliestMillis = triggerMillis
                    matchingIds.clear()
                    matchingIds.add(alarm.id)
                }
                triggerMillis == earliestMillis -> {
                    matchingIds.add(alarm.id)
                }
            }
        }

        val earliest = earliestMillis ?: return null
        return NextTriggerBatch(
            triggerMillis = earliest,
            alarmIds = matchingIds.toList()
        )
    }
}
