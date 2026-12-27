package com.infinitealarm.app.engine

import java.time.DayOfWeek

object DayOfWeekMask {
    const val NONE = 0
    const val MON = 1
    const val TUE = 2
    const val WED = 4
    const val THU = 8
    const val FRI = 16
    const val SAT = 32
    const val SUN = 64

    const val WEEKDAYS = MON or TUE or WED or THU or FRI
    const val WEEKENDS = SAT or SUN
    const val DAILY = WEEKDAYS or WEEKENDS

    fun fromDayOfWeek(dayOfWeek: DayOfWeek): Int = when (dayOfWeek) {
        DayOfWeek.MONDAY -> MON
        DayOfWeek.TUESDAY -> TUE
        DayOfWeek.WEDNESDAY -> WED
        DayOfWeek.THURSDAY -> THU
        DayOfWeek.FRIDAY -> FRI
        DayOfWeek.SATURDAY -> SAT
        DayOfWeek.SUNDAY -> SUN
    }

    fun matches(mask: Int, dayOfWeek: DayOfWeek): Boolean =
        mask != NONE && (mask and fromDayOfWeek(dayOfWeek)) != 0
}
