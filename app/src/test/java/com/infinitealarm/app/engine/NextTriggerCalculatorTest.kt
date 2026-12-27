package com.infinitealarm.app.engine

import com.infinitealarm.app.data.AlarmEntity
import com.infinitealarm.app.data.ExceptDateEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class NextTriggerCalculatorTest {

    private val utc = ZoneId.of("UTC")

    private fun zdt(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        zone: ZoneId = utc
    ): ZonedDateTime = ZonedDateTime.of(
        LocalDate.of(year, month, day),
        LocalTime.of(hour, minute, second),
        zone
    )

    @Test
    fun dayOfWeekMask_noneNeverMatchesAnyDay() {
        DayOfWeek.entries.forEach { day ->
            assertFalse(DayOfWeekMask.matches(DayOfWeekMask.NONE, day))
        }
        assertEquals(31, DayOfWeekMask.WEEKDAYS)
        assertEquals(96, DayOfWeekMask.WEEKENDS)
        assertEquals(127, DayOfWeekMask.DAILY)
    }

    @Test
    fun oneTime_futureToday_schedulesTodayAtExactMinuteBoundary() {
        val now = zdt(2026, 12, 21, 8, 0, second = 45)
        val alarm = AlarmEntity(id = 1, hour = 9, minute = 30, repeatDaysMask = DayOfWeekMask.NONE)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 21, 9, 30, second = 0).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun oneTime_pastToday_schedulesTomorrow() {
        val now = zdt(2026, 12, 21, 10, 0)
        val alarm = AlarmEntity(id = 1, hour = 9, minute = 30, repeatDaysMask = DayOfWeekMask.NONE)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 22, 9, 30).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun oneTime_skipsSingleAndMultipleConsecutiveExceptDates() {
        val now = zdt(2026, 12, 24, 7, 0)
        val alarm = AlarmEntity(id = 1, hour = 8, minute = 0, repeatDaysMask = DayOfWeekMask.NONE)

        val singleSkip = setOf(LocalDate.of(2026, 12, 24))
        assertEquals(
            zdt(2026, 12, 25, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, singleSkip, now)
        )

        val consecutiveSkips = setOf(
            LocalDate.of(2026, 12, 24),
            LocalDate.of(2026, 12, 25),
            LocalDate.of(2026, 12, 26),
            LocalDate.of(2026, 12, 27)
        )
        assertEquals(
            zdt(2026, 12, 28, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, consecutiveSkips, now)
        )
    }

    @Test
    fun oneTime_ignoresLegacySnoozeUntilMillisField() {
        val now = zdt(2026, 12, 21, 8, 0)
        val alarm = AlarmEntity(
            id = 1,
            hour = 9,
            minute = 0,
            repeatDaysMask = DayOfWeekMask.NONE,
            snoozeUntilMillis = zdt(2026, 12, 21, 8, 5).toInstant().toEpochMilli()
        )

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 21, 9, 0).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun weekdays_saturdayAndSundayAdvanceToMonday() {
        val alarm = AlarmEntity(id = 2, hour = 7, minute = 30, repeatDaysMask = DayOfWeekMask.WEEKDAYS)
        val expectedMonday = zdt(2026, 12, 21, 7, 30).toInstant().toEpochMilli()

        // 2026-12-19 is Saturday, 2026-12-20 is Sunday
        assertEquals(
            expectedMonday,
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), zdt(2026, 12, 19, 6, 0))
        )
        assertEquals(
            expectedMonday,
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), zdt(2026, 12, 20, 6, 0))
        )
    }

    @Test
    fun weekdays_friday2359WithMidnightAlarm_advancesToMonday() {
        // 2026-12-18 is Friday, 2026-12-21 is Monday
        val now = zdt(2026, 12, 18, 23, 59)
        val alarm = AlarmEntity(id = 3, hour = 0, minute = 0, repeatDaysMask = DayOfWeekMask.WEEKDAYS)

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), now)

        assertEquals(zdt(2026, 12, 21, 0, 0).toInstant().toEpochMilli(), trigger)
    }

    @Test
    fun weekdays_mondayExcluded_advancesToTuesday_andMultipleConsecutiveExcludedToNextValidWeekday() {
        // 2026-12-20 is Sunday, 2026-12-21 is Monday
        val now = zdt(2026, 12, 20, 12, 0)
        val alarm = AlarmEntity(id = 4, hour = 8, minute = 0, repeatDaysMask = DayOfWeekMask.WEEKDAYS)

        val mondayExcluded = setOf(LocalDate.of(2026, 12, 21))
        assertEquals(
            zdt(2026, 12, 22, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, mondayExcluded, now)
        )

        val monToWedExcluded = setOf(
            LocalDate.of(2026, 12, 21),
            LocalDate.of(2026, 12, 22),
            LocalDate.of(2026, 12, 23)
        )
        assertEquals(
            zdt(2026, 12, 24, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, monToWedExcluded, now)
        )
    }

    @Test
    fun weekdays_allWeekdaysExcludedWithinLookahead_returnsNull() {
        val now = zdt(2026, 12, 21, 7, 0)
        val alarm = AlarmEntity(id = 5, hour = 8, minute = 0, repeatDaysMask = DayOfWeekMask.WEEKDAYS)
        val allDates = (0L..366L).map { now.toLocalDate().plusDays(it) }.toSet()

        val trigger = NextTriggerCalculator.calculateNextTriggerMillis(alarm, allDates, now)

        assertNull(trigger)
    }

    @Test
    fun weekends_wednesdayToSaturday_saturdayAfterTimeToSunday_sundayAfterTimeToNextSaturday() {
        val alarm = AlarmEntity(id = 6, hour = 9, minute = 0, repeatDaysMask = DayOfWeekMask.WEEKENDS)

        // 2026-12-23 is Wednesday -> 2026-12-26 Saturday
        assertEquals(
            zdt(2026, 12, 26, 9, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), zdt(2026, 12, 23, 10, 0))
        )

        // 2026-12-26 Saturday 10:00 -> 2026-12-27 Sunday 09:00
        assertEquals(
            zdt(2026, 12, 27, 9, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), zdt(2026, 12, 26, 10, 0))
        )

        // 2026-12-27 Sunday 10:00 -> 2027-01-02 Saturday 09:00
        assertEquals(
            zdt(2027, 1, 2, 9, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), zdt(2026, 12, 27, 10, 0))
        )
    }

    @Test
    fun dailyAndCustomMonWedFri_triggerPlus1msAdvancesFiredAlarmWithoutSkippingBackToBackMinute() {
        // 2026-12-21 is Monday
        val monday0800 = zdt(2026, 12, 21, 8, 0)
        val monday0800Millis = monday0800.toInstant().toEpochMilli()
        val afterFireZdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(monday0800Millis + 1L), utc)

        val daily0800 = AlarmEntity(id = 10, hour = 8, minute = 0, repeatDaysMask = DayOfWeekMask.DAILY)
        val daily0801 = AlarmEntity(id = 11, hour = 8, minute = 1, repeatDaysMask = DayOfWeekMask.DAILY)

        // Fired 08:00 advances to Tuesday 08:00
        assertEquals(
            zdt(2026, 12, 22, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(daily0800, emptySet(), afterFireZdt)
        )
        // Back-to-back 08:01 is NOT skipped; it is the earliest next trigger at Monday 08:01
        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(daily0800, daily0801),
            allExceptDates = emptyList(),
            now = afterFireZdt
        )
        assertNotNull(batch)
        assertEquals(zdt(2026, 12, 21, 8, 1).toInstant().toEpochMilli(), batch!!.triggerMillis)
        assertEquals(listOf(11L), batch.alarmIds)

        // Custom Mon/Wed/Fri at 08:00 fired on Monday -> advances to Wednesday 2026-12-23 08:00
        val mwfMask = DayOfWeekMask.MON or DayOfWeekMask.WED or DayOfWeekMask.FRI
        val mwfAlarm = AlarmEntity(id = 12, hour = 8, minute = 0, repeatDaysMask = mwfMask)
        assertEquals(
            zdt(2026, 12, 23, 8, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(mwfAlarm, emptySet(), afterFireZdt)
        )
    }

    @Test
    fun timezoneChange_computesLocalWallClockInNewZone() {
        val alarm = AlarmEntity(id = 20, hour = 8, minute = 0, repeatDaysMask = DayOfWeekMask.DAILY)
        val dhakaZone = ZoneId.of("Asia/Dhaka") // UTC+6
        val nyZone = ZoneId.of("America/New_York") // UTC-5 in Dec

        val dhakaNow = zdt(2026, 12, 21, 7, 0, zone = dhakaZone)
        val nyNow = zdt(2026, 12, 21, 7, 0, zone = nyZone)

        assertEquals(
            zdt(2026, 12, 21, 8, 0, zone = dhakaZone).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), dhakaNow)
        )
        assertEquals(
            zdt(2026, 12, 21, 8, 0, zone = nyZone).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), nyNow)
        )
    }

    @Test
    fun simultaneousExactTimestampAlarms_collectedTogetherRespectingGroupExceptDate() {
        val now = zdt(2026, 12, 21, 7, 0)
        val alarm1 = AlarmEntity(id = 30, hour = 8, minute = 0, groupName = "Office", repeatDaysMask = DayOfWeekMask.DAILY)
        val alarm2 = AlarmEntity(id = 31, hour = 8, minute = 0, groupName = "Personal", repeatDaysMask = DayOfWeekMask.NONE)
        val alarm3 = AlarmEntity(id = 32, hour = 8, minute = 0, groupName = "Personal", repeatDaysMask = DayOfWeekMask.WEEKDAYS)
        val disabled = AlarmEntity(id = 33, hour = 8, minute = 0, isEnabled = false, repeatDaysMask = DayOfWeekMask.DAILY)

        val exceptDates = listOf(
            ExceptDateEntity(
                dateEpochDay = LocalDate.of(2026, 12, 21).toEpochDay(),
                reason = "Office Holiday",
                scopeType = ExceptDateEntity.SCOPE_GROUP,
                scopeTarget = "Office"
            )
        )

        val batch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(alarm1, alarm2, alarm3, disabled),
            allExceptDates = exceptDates,
            now = now
        )

        assertNotNull(batch)
        assertEquals(zdt(2026, 12, 21, 8, 0).toInstant().toEpochMilli(), batch!!.triggerMillis)
        assertEquals(listOf(31L, 32L), batch.alarmIds)
    }

    @Test
    fun skipUpcomingRepeatingAlarm_perAlarmExceptDateAdvancesOnlyThatAlarmPastTodayWhileKeepingEnabled() {
        // 2026-12-21 is Monday, 2026-12-22 is Tuesday
        val now = zdt(2026, 12, 21, 6, 35)
        val firstAlarm = AlarmEntity(
            id = 40,
            hour = 7,
            minute = 0,
            groupName = "Morning Office",
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.WEEKDAYS
        )
        val secondAlarm = AlarmEntity(
            id = 41,
            hour = 7,
            minute = 15,
            groupName = "Morning Office",
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.WEEKDAYS
        )

        val skipFirstToday = listOf(
            ExceptDateEntity(
                dateEpochDay = LocalDate.of(2026, 12, 21).toEpochDay(),
                reason = "Skipped",
                scopeType = ExceptDateEntity.SCOPE_ALARM,
                scopeTarget = firstAlarm.id.toString()
            )
        )

        val firstNext = NextTriggerCalculator.calculateNextTriggerMillis(
            alarm = firstAlarm,
            exceptDates = NextTriggerCalculator.resolveExceptDatesForAlarm(firstAlarm, skipFirstToday),
            now = now
        )
        assertEquals(true, firstAlarm.isEnabled)
        assertEquals(zdt(2026, 12, 22, 7, 0).toInstant().toEpochMilli(), firstNext)

        val earliestBatch = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(firstAlarm, secondAlarm),
            allExceptDates = skipFirstToday,
            now = now
        )
        assertNotNull(earliestBatch)
        assertEquals(zdt(2026, 12, 21, 7, 15).toInstant().toEpochMilli(), earliestBatch!!.triggerMillis)
        assertEquals(listOf(41L), earliestBatch.alarmIds)
    }

    @Test
    fun skipUpcomingGroupToday_groupExceptDateAdvancesAllGroupAlarmsPastTodayWhileKeepingEnabled() {
        // 2026-12-21 is Monday, 2026-12-22 is Tuesday
        val now = zdt(2026, 12, 21, 6, 35)
        val office700 = AlarmEntity(
            id = 50,
            hour = 7,
            minute = 0,
            groupName = "Morning Office",
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.WEEKDAYS
        )
        val office715 = AlarmEntity(
            id = 51,
            hour = 7,
            minute = 15,
            groupName = "Morning Office",
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.WEEKDAYS
        )
        val gym800 = AlarmEntity(
            id = 52,
            hour = 8,
            minute = 0,
            groupName = "Gym",
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.DAILY
        )

        val skipOfficeGroupToday = listOf(
            ExceptDateEntity(
                dateEpochDay = LocalDate.of(2026, 12, 21).toEpochDay(),
                reason = "Skipped group",
                scopeType = ExceptDateEntity.SCOPE_GROUP,
                scopeTarget = "Morning Office"
            )
        )

        assertEquals(true, office700.isEnabled)
        assertEquals(true, office715.isEnabled)

        assertEquals(
            zdt(2026, 12, 22, 7, 0).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(
                office700,
                NextTriggerCalculator.resolveExceptDatesForAlarm(office700, skipOfficeGroupToday),
                now
            )
        )
        assertEquals(
            zdt(2026, 12, 22, 7, 15).toInstant().toEpochMilli(),
            NextTriggerCalculator.calculateNextTriggerMillis(
                office715,
                NextTriggerCalculator.resolveExceptDatesForAlarm(office715, skipOfficeGroupToday),
                now
            )
        )

        // Next earliest across all alarms is Gym at 8:00 today
        val earliestWithOtherGroup = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(office700, office715, gym800),
            allExceptDates = skipOfficeGroupToday,
            now = now
        )
        assertNotNull(earliestWithOtherGroup)
        assertEquals(zdt(2026, 12, 21, 8, 0).toInstant().toEpochMilli(), earliestWithOtherGroup!!.triggerMillis)
        assertEquals(listOf(52L), earliestWithOtherGroup.alarmIds)

        // When only Morning Office alarms exist, next earliest advances to Tuesday 7:00
        val earliestOfficeOnly = NextTriggerCalculator.findEarliestNextTrigger(
            alarms = listOf(office700, office715),
            allExceptDates = skipOfficeGroupToday,
            now = now
        )
        assertNotNull(earliestOfficeOnly)
        assertEquals(zdt(2026, 12, 22, 7, 0).toInstant().toEpochMilli(), earliestOfficeOnly!!.triggerMillis)
        assertEquals(listOf(50L), earliestOfficeOnly.alarmIds)
    }

    @Test
    fun oneTime_expiredTargetMillis_returnsNullAndFlagsExpiredInsteadOfRollingToTomorrow() {
        val scheduledAt0800 = zdt(2026, 12, 21, 8, 0).toInstant().toEpochMilli()
        val alarm = AlarmEntity(
            id = 60,
            hour = 8,
            minute = 0,
            isEnabled = true,
            repeatDaysMask = DayOfWeekMask.NONE,
            oneTimeTriggerMillis = scheduledAt0800
        )

        // Before 08:00 -> still scheduled for 08:00 today
        val before = zdt(2026, 12, 21, 7, 30)
        assertFalse(NextTriggerCalculator.isExpiredOneTimeAlarm(alarm, before.toInstant().toEpochMilli()))
        assertEquals(scheduledAt0800, NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), before))

        // After 08:00 (e.g., phone booted at 09:00) -> expired, returns null (does NOT roll to Dec 22)
        val after = zdt(2026, 12, 21, 9, 0)
        assertEquals(true, NextTriggerCalculator.isExpiredOneTimeAlarm(alarm, after.toInstant().toEpochMilli()))
        assertNull(NextTriggerCalculator.calculateNextTriggerMillis(alarm, emptySet(), after))
    }
}
