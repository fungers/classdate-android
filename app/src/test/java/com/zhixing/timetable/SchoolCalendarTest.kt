package com.zhixing.timetable

import com.zhixing.timetable.util.SchoolCalendars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class SchoolCalendarTest {

    private val calendars = SchoolCalendars.ALL

    @Test
    fun everyTermStartsOnMonday() {
        calendars.forEach { year ->
            year.terms.forEach { term ->
                assertEquals(
                    "${year.id} ${term.name} 应从周一开始",
                    DayOfWeek.MONDAY,
                    term.start.dayOfWeek
                )
            }
        }
    }

    @Test
    fun everyTermLastsNineteenWeeks() {
        calendars.forEach { year ->
            year.terms.forEach { term ->
                assertEquals(19, term.weeks)
                assertEquals(18L, java.time.temporal.ChronoUnit.WEEKS.between(term.start, term.end))
            }
        }
    }

    @Test
    fun termsAndBreaksAreContiguous() {
        calendars.forEach { year ->
            assertEquals(year.firstTerm.end.plusDays(1), year.winterBreak.start)
            assertEquals(year.winterBreak.end.plusDays(1), year.secondTerm.start)
            assertEquals(year.secondTerm.end.plusDays(1), year.summerBreak.start)
            assertEquals(year.startDate, year.firstTerm.start)
            assertEquals(year.endDate, year.summerBreak.end)
        }
    }

    @Test
    fun weekOfFindsTeachingWeek() {
        val year = SchoolCalendars.ALL.first { it.id == "2026-2027" }
        assertEquals(1, year.weekOf(LocalDate.of(2026, 8, 31)))
        assertEquals(1, year.weekOf(LocalDate.of(2026, 9, 6)))
        assertEquals(14, year.weekOf(LocalDate.of(2026, 11, 30)))
        assertEquals(19, year.weekOf(LocalDate.of(2027, 1, 10)))
        assertNull(year.weekOf(LocalDate.of(2027, 1, 11)))
        assertNull(year.weekOf(LocalDate.of(2027, 2, 21)))
        assertEquals(1, year.weekOf(LocalDate.of(2027, 2, 22)))
    }

    @Test
    fun weekBoundsCoverMondayToSunday() {
        val year = SchoolCalendars.ALL.first { it.id == "2026-2027" }
        val term = year.secondTerm
        assertEquals(LocalDate.of(2027, 2, 22), term.weekStart(1))
        assertEquals(LocalDate.of(2027, 2, 28), term.weekEnd(1))
        assertEquals(LocalDate.of(2027, 6, 28), term.weekStart(19))
        assertEquals(LocalDate.of(2027, 7, 4), term.weekEnd(19))
    }

    @Test
    fun breakWeeksMatchPublishedWeeks() {
        val current = SchoolCalendars.ALL.first { it.id == "2026-2027" }
        assertEquals(6, current.winterBreak.weeks)
        assertEquals(8, current.summerBreak.weeks)
        val previous = SchoolCalendars.ALL.first { it.id == "2025-2026" }
        assertEquals(7, previous.winterBreak.weeks)
        assertEquals(7, previous.summerBreak.weeks)
    }

    @Test
    fun forDatePicksOwningYear() {
        assertEquals("2026-2027", SchoolCalendars.forDate(LocalDate.of(2026, 12, 1)).id)
        assertEquals("2025-2026", SchoolCalendars.forDate(LocalDate.of(2026, 4, 1)).id)
        // 两个学年的假期在 8 月 31 日到 9 月 6 日重叠，以新学年为准
        assertEquals("2026-2027", SchoolCalendars.forDate(LocalDate.of(2026, 8, 31)).id)
        assertEquals("2026-2027", SchoolCalendars.forDate(LocalDate.of(2026, 9, 6)).id)
    }

    @Test
    fun publishedYearsAreNewestFirst() {
        assertTrue(calendars.size >= 2)
        assertEquals(calendars.map { it.id }.distinct().size, calendars.size)
        calendars.zipWithNext().forEach { (newer, older) ->
            assertTrue("${newer.id} 应排在 ${older.id} 前面", newer.startDate.isAfter(older.startDate))
        }
    }
}
