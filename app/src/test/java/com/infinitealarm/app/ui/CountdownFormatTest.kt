package com.infinitealarm.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CountdownFormatTest {

    @Test
    fun negativeAndZeroReturnLessThanOneMinute() {
        assertEquals("< 1m", formatCountdown(-5_000L))
        assertEquals("< 1m", formatCountdown(0L))
        assertEquals("< 1m", formatCountdown(59_999L))
    }

    @Test
    fun minutesOnlyUnderOneHour() {
        assertEquals("1m", formatCountdown(60_000L))
        assertEquals("12m", formatCountdown(12 * 60_000L + 30_000L))
        assertEquals("59m", formatCountdown(59 * 60_000L + 59_000L))
    }

    @Test
    fun hoursAndMinutesBetweenOneAndTwentyFourHours() {
        assertEquals("1h 0m", formatCountdown(60 * 60_000L))
        assertEquals("3h 45m", formatCountdown((3 * 60 + 45) * 60_000L))
        assertEquals("23h 59m", formatCountdown((23 * 60 + 59) * 60_000L))
    }

    @Test
    fun daysHoursAndMinutesAtOrAboveTwentyFourHours() {
        assertEquals("1d 0h 0m", formatCountdown(24 * 60 * 60_000L))
        assertEquals("1d 4h 12m", formatCountdown(((24 + 4) * 60 + 12) * 60_000L))
    }
}
