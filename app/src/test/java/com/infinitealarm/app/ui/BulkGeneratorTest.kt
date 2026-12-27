package com.infinitealarm.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class BulkGeneratorTest {

    @Test
    fun standardRange_generatesInclusiveTimes() {
        val result = generateBulkAlarmTimes(
            from = LocalTime.of(7, 0),
            to = LocalTime.of(8, 0),
            intervalMinutes = 15
        )
        assertEquals(
            listOf(
                LocalTime.of(7, 0),
                LocalTime.of(7, 15),
                LocalTime.of(7, 30),
                LocalTime.of(7, 45),
                LocalTime.of(8, 0)
            ),
            result
        )
    }

    @Test
    fun overnightWrap_crossesMidnightCorrectly() {
        val result = generateBulkAlarmTimes(
            from = LocalTime.of(23, 0),
            to = LocalTime.of(1, 0),
            intervalMinutes = 30
        )
        assertEquals(
            listOf(
                LocalTime.of(23, 0),
                LocalTime.of(23, 30),
                LocalTime.of(0, 0),
                LocalTime.of(0, 30),
                LocalTime.of(1, 0)
            ),
            result
        )
    }

    @Test
    fun equalFromAndTo_generatesSingleAlarm() {
        val result = generateBulkAlarmTimes(
            from = LocalTime.of(9, 30),
            to = LocalTime.of(9, 30),
            intervalMinutes = 10
        )
        assertEquals(listOf(LocalTime.of(9, 30)), result)
    }

    @Test
    fun zeroOrNegativeInterval_returnsEmptyList() {
        assertEquals(emptyList<LocalTime>(), generateBulkAlarmTimes(LocalTime.of(7, 0), LocalTime.of(8, 0), 0))
        assertEquals(emptyList<LocalTime>(), generateBulkAlarmTimes(LocalTime.of(7, 0), LocalTime.of(8, 0), -5))
    }
}
