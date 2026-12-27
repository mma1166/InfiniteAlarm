package com.infinitealarm.app.engine

import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.ExceptDateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NextTriggerCalculatorTest {

    private val zone = ZoneId.of("UTC")

    private fun zdt(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int = 0): ZonedDateTime =
        ZonedDateTime.of(LocalDate.of(year, month, day), LocalTime.of(hour, minute, second), zone)

    @Test
    fun oneTimeAlarm_laterToday_schedulesToday() {
        val now = zdt(2026, 12, 21, 8, 0)
        val alarm = AlarmEntity(id = 1, hour = 9, minute = 30, repeatDaysMask = 0)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 21, 9, 30).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun oneTimeAlarm_alreadyPassedToday_schedulesTomorrow() {
        val now = zdt(2026, 12, 21, 10, 0)
        val alarm = AlarmEntity(id = 1, hour = 9, minute = 30, repeatDaysMask = 0)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 22, 9, 30).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun repeatingMonToFri_fridayAfterAlarm_skipsWeekendToMonday() {
        // 2026-12-18 is Friday
        val now = zdt(2026, 12, 18, 9, 0)
        val alarm = AlarmEntity(
            id = 2,
            hour = 7,
            minute = 30,
            repeatDaysMask = NextTriggerCalculator.WEEKDAYS_MASK
        )

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        // Next Monday is 2026-12-21
        assertEquals(zdt(2026, 12, 21, 7, 30).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun repeatingMonToFri_skipsGlobalExceptDate_fridayDec25ToMondayDec28() {
        // 2026-12-24 is Thursday, 2026-12-25 is Friday (Christmas), 2026-12-28 is Monday
        val now = zdt(2026, 12, 24, 10, 0)
        val alarm = AlarmEntity(
            id = 3,
            hour = 8,
            minute = 0,
            repeatDaysMask = NextTriggerCalculator.WEEKDAYS_MASK
        )
        val exceptDates = listOf(
            ExceptDateEntity(
                dateEpochDay = LocalDate.of(2026, 12, 25).toEpochDay(),
                reason = "Christmas",
                scopeType = ExceptDateEntity.SCOPE_GLOBAL,
                scopeTarget = null
            )
        )

        val batch = NextTriggerCalculator.findEarliestNextTrigger(listOf(alarm), exceptDates, now)

        assertNotNull(batch)
        assertEquals(zdt(2026, 12, 28, 8, 0).toInstant().toEpochMilli(), batch!!.triggerMillis)
        assertEquals(listOf(3L), batch.alarmIds)
    }

    @Test
    fun overnightMidnightRollover_schedulesNextDayEarlyMorning() {
        val now = zdt(2026, 12, 31, 23, 55)
        val alarm = AlarmEntity(id = 4, hour = 0, minute = 10, repeatDaysMask = 0)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2027, 1, 1, 0, 10).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun snoozeOverride_futureSnoozeOverridesRegularSchedule() {
        val now = zdt(2026, 12, 21, 8, 0)
        val snoozeMillis = zdt(2026, 12, 21, 8, 10).toInstant().toEpochMilli()
        val alarm = AlarmEntity(
            id = 5,
            hour = 7,
            minute = 0,
            repeatDaysMask = NextTriggerCalculator.WEEKDAYS_MASK,
            snoozeUntilMillis = snoozeMillis
        )

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(snoozeMillis, trigger)
    }

    @Test
    fun snoozeOverride_expiredSnoozeFallsBackToRegularSchedule() {
        val now = zdt(2026, 12, 21, 8, 0)
        val expiredSnoozeMillis = zdt(2026, 12, 21, 7, 50).toInstant().toEpochMilli()
        val alarm = AlarmEntity(
            id = 6,
            hour = 9,
            minute = 0,
            repeatDaysMask = 0,
            snoozeUntilMillis = expiredSnoozeMillis
        )

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 21, 9, 0).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun snoozeOverride_oneTimeAlarmStillEnabled_computesSnoozeUntilMillis() {
        val now = zdt(2026, 12, 21, 8, 0)
        val snoozeMillis = zdt(2026, 12, 21, 8, 5).toInstant().toEpochMilli()
        val alarm = AlarmEntity(
            id = 8,
            hour = 8,
            minute = 0,
            isEnabled = true,
            repeatDaysMask = 0,
            snoozeUntilMillis = snoozeMillis
        )

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)
        val batch = NextTriggerCalculator.findEarliestNextTrigger(listOf(alarm), emptySet<ExceptDateEntity>().toList(), now)

        assertEquals(snoozeMillis, trigger)
        assertNotNull(batch)
        assertEquals(snoozeMillis, batch!!.triggerMillis)
        assertEquals(listOf(8L), batch.alarmIds)
    }

    @Test
    fun disabledAlarm_returnsNull() {
        val now = zdt(2026, 12, 21, 8, 0)
        val alarm = AlarmEntity(id = 7, hour = 9, minute = 0, isEnabled = false)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertNull(trigger)
    }

    @Test
    fun findEarliestNextTrigger_groupsSimultaneousAlarmsAndRespectsGroupScope() {
        val now = zdt(2026, 12, 21, 7, 0)
        val alarm1 = AlarmEntity(id = 10, hour = 8, minute = 0, groupName = "Office")
        val alarm2 = AlarmEntity(id = 11, hour = 8, minute = 0, groupName = "Personal")
        val alarm3 = AlarmEntity(id = 12, hour = 8, minute = 0, groupName = "Personal")

        val exceptDates = listOf(
            ExceptDateEntity(
                dateEpochDay = LocalDate.of(2026, 12, 21).toEpochDay(),
                reason = "Office Holiday",
                scopeType = ExceptDateEntity.SCOPE_GROUP,
                scopeTarget = "Office"
            )
        )

        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(alarm1, alarm2, alarm3),
            allExceptDates = exceptDates,
            now = now
        )

        assertNotNull(batch)
        assertEquals(zdt(2026, 12, 21, 8, 0).toInstant().toEpochMilli(), batch!!.triggerMillis)
        assertEquals(listOf(11L, 12L), batch.alarmIds)
    }
}
