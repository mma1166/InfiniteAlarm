package com.infinitealarm.app.engine

import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.ExceptDateEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

data class NextTriggerBatch(
    val triggerMillis: Long,
    val alarmIds: List<Long>
)

object NextTriggerCalculator {

    const val MONDAY = 1
    const val TUESDAY = 2
    const val WEDNESDAY = 4
    const val THURSDAY = 8
    const val FRIDAY = 16
    const val SATURDAY = 32
    const val SUNDAY = 64

    const val WEEKDAYS_MASK = MONDAY or TUESDAY or WEDNESDAY or THURSDAY or FRIDAY
    const val WEEKENDS_MASK = SATURDAY or SUNDAY
    const val EVERY_DAY_MASK = WEEKDAYS_MASK or WEEKENDS_MASK

    private const val MAX_LOOKAHEAD_DAYS = 366

    fun dayOfWeekToBit(dayOfWeek: DayOfWeek): Int = when (dayOfWeek) {
        DayOfWeek.MONDAY -> MONDAY
        DayOfWeek.TUESDAY -> TUESDAY
        DayOfWeek.WEDNESDAY -> WEDNESDAY
        DayOfWeek.THURSDAY -> THURSDAY
        DayOfWeek.FRIDAY -> FRIDAY
        DayOfWeek.SATURDAY -> SATURDAY
        DayOfWeek.SUNDAY -> SUNDAY
    }

    fun calculateNextTriggerMillis(
        alarm: AlarmEntity,
        exceptDates: Set<LocalDate>,
        now: ZonedDateTime
    ): Long? {
        if (!alarm.isEnabled) return null

        val nowMillis = now.toInstant().toEpochMilli()
        val snoozeUntil = alarm.snoozeUntilMillis
        if (snoozeUntil != null && snoozeUntil > nowMillis) {
            return snoozeUntil
        }

        val targetTime = LocalTime.of(alarm.hour, alarm.minute)

        if (alarm.repeatDaysMask == 0) {
            var candidateDate = now.toLocalDate()
            val todayCandidate = ZonedDateTime.of(candidateDate, targetTime, now.zone)
            if (!todayCandidate.isAfter(now)) {
                candidateDate = candidateDate.plusDays(1)
            }
            for (i in 0 until MAX_LOOKAHEAD_DAYS) {
                if (candidateDate !in exceptDates) {
                    return ZonedDateTime.of(candidateDate, targetTime, now.zone)
                        .toInstant()
                        .toEpochMilli()
                }
                candidateDate = candidateDate.plusDays(1)
            }
            return null
        }

        for (dayOffset in 0..MAX_LOOKAHEAD_DAYS) {
            val candidateDate = now.toLocalDate().plusDays(dayOffset.toLong())
            val candidate = ZonedDateTime.of(candidateDate, targetTime, now.zone)
            val dayBit = dayOfWeekToBit(candidateDate.dayOfWeek)
            if (candidate.isAfter(now) &&
                (alarm.repeatDaysMask and dayBit) != 0 &&
                candidateDate !in exceptDates
            ) {
                return candidate.toInstant().toEpochMilli()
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
