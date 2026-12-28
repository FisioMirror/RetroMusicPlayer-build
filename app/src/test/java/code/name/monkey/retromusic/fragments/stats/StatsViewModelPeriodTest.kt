/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Test

class StatsViewModelPeriodTest {

    private val now: Long = Calendar.getInstance().apply {
        set(2026, Calendar.MARCH, 15, 12, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test
    fun previousRangeIsContiguousForEveryPeriod() {
        for (period in StatsViewModel.Period.entries) {
            val current = StatsViewModel.rangeFor(period, now)
            val previous = StatsViewModel.previousRangeFor(period, now)

            assertEquals("El período anterior debe terminar donde empieza el actual: $period",
                current.first, previous.second)
            assertEquals("El rango anterior debe ser anterior: $period",
                true, previous.first < previous.second)
        }
    }

    @Test
    fun previousRangeUsesCalendarBoundaries() {
        val dayCurrent = StatsViewModel.rangeFor(StatsViewModel.Period.DAY, now)
        val dayPrevious = StatsViewModel.previousRangeFor(StatsViewModel.Period.DAY, now)
        assertEquals(startOfDay(dayCurrent.first), dayPrevious.second)
        assertEquals(shift(dayCurrent.first, Calendar.DAY_OF_YEAR, -1), dayPrevious.first)

        val weekCurrent = StatsViewModel.rangeFor(StatsViewModel.Period.WEEK, now)
        val weekPrevious = StatsViewModel.previousRangeFor(StatsViewModel.Period.WEEK, now)
        assertEquals(shift(weekCurrent.first, Calendar.DAY_OF_YEAR, -7), weekPrevious.first)
        assertEquals(weekCurrent.first, weekPrevious.second)

        val monthCurrent = StatsViewModel.rangeFor(StatsViewModel.Period.MONTH, now)
        val monthPrevious = StatsViewModel.previousRangeFor(StatsViewModel.Period.MONTH, now)
        assertEquals(shift(monthCurrent.first, Calendar.MONTH, -1), monthPrevious.first)
        assertEquals(monthCurrent.first, monthPrevious.second)

        val yearCurrent = StatsViewModel.rangeFor(StatsViewModel.Period.YEAR, now)
        val yearPrevious = StatsViewModel.previousRangeFor(StatsViewModel.Period.YEAR, now)
        assertEquals(shift(yearCurrent.first, Calendar.YEAR, -1), yearPrevious.first)
        assertEquals(yearCurrent.first, yearPrevious.second)
    }

    private fun startOfDay(millis: Long): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun shift(millis: Long, field: Int, amount: Int): Long = Calendar.getInstance().apply {
        timeInMillis = millis
        add(field, amount)
    }.timeInMillis
}
