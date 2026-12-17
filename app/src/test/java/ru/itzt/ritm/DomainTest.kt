package ru.itzt.ritm

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DomainTest {
    private val monday = LocalDate.of(2026, 11, 2)
    private val wednesday = monday.plusDays(2)
    private val habit = Habit(id = "h", name = "Читать", created = monday.toEpochDay())
    private fun rules(days: Int = 127, target: Int = 1) = listOf(Rule("h", habit.created, days, target))
    private fun marks(vararg offsets: Long) = offsets.associate { monday.plusDays(it).toEpochDay() to 1 }
    @Test fun unfinishedTodayDoesNotBreakStreak() { assertEquals(2, Domain.metrics(habit, rules(), marks(0, 1), wednesday).current) }
    @Test fun completedTodayExtendsStreak() { assertEquals(3, Domain.metrics(habit, rules(), marks(0, 1, 2), wednesday).current) }
    @Test fun missedYesterdayBreaksStreak() { assertEquals(0, Domain.metrics(habit, rules(), marks(0), wednesday).current) }
    @Test fun restDayDoesNotBreakStreak() { assertEquals(1, Domain.metrics(habit, rules(21), marks(0), wednesday).current) }
    @Test fun bestSurvivesGap() { assertEquals(2, Domain.metrics(habit, rules(), marks(0, 1, 4), monday.plusDays(4)).best) }
    @Test fun quantitativeTarget() { assertFalse(Domain.complete(rules(target = 8), mapOf(habit.created to 7), monday)); assertTrue(Domain.complete(rules(target = 8), mapOf(habit.created to 8), monday)) }
    @Test fun noDaysBeforeCreation() { assertFalse(Domain.scheduled(habit, rules(), monday.minusDays(1))) }
    @Test fun statisticsRespectPeriod() { val m = Domain.metrics(habit, rules(), marks(0, 1, 2), wednesday, wednesday); assertEquals(1, m.planned); assertEquals(100, m.percent) }
    @Test fun emptyDenominator() { assertEquals(0, Domain.metrics(habit, rules(64), emptyMap(), wednesday).percent) }
    @Test fun archiveStopsNewDays() { assertFalse(Domain.scheduled(habit.copy(archivedOn = wednesday.toEpochDay()), rules(), wednesday)) }
    @Test fun revisedSchedulePreservesPast() {
        val r = rules() + Rule("h", wednesday.toEpochDay(), 64, 8)
        assertTrue(Domain.scheduled(habit, r, monday)); assertFalse(Domain.scheduled(habit, r, wednesday))
        assertTrue(Domain.complete(r, marks(0), monday)); assertFalse(Domain.complete(r, marks(2), wednesday))
    }
    @Test fun ruleOrderDoesNotMatter() { val r = (rules() + Rule("h", wednesday.toEpochDay(), 64, 8)).reversed(); assertEquals(8, Domain.rule(r, wednesday)?.target) }
    @Test fun correctionRestoresStreak() { assertEquals(3, Domain.metrics(habit, rules(), marks(0, 1, 2), wednesday).current) }
    @Test fun leapDay() {
        val start = LocalDate.of(2024, 2, 28); val h = habit.copy(created = start.toEpochDay())
        val r = listOf(Rule("h", h.created)); val entries = (0L..2L).associate { start.plusDays(it).toEpochDay() to 1 }
        assertEquals(3, Domain.metrics(h, r, entries, LocalDate.of(2024, 3, 1)).current)
    }
    @Test fun yearBoundary() {
        val start = LocalDate.of(2025, 12, 31); val h = habit.copy(created = start.toEpochDay())
        assertEquals(1, Domain.metrics(h, listOf(Rule("h", h.created)), mapOf(h.created to 1), LocalDate.of(2026, 1, 1)).current)
    }
    @Test fun summaryCountsEachScheduledDayAndSkipsInactiveHabits() {
        val weekend = habit.copy(id = "weekend")
        val archived = habit.copy(id = "archived", archivedOn = wednesday.toEpochDay())
        val backup = Backup(
            habits = listOf(habit, weekend, archived),
            rules = rules() + Rule(weekend.id, habit.created, 96) + Rule(archived.id, habit.created),
            entries = listOf(Entry(habit.id, habit.created, 1), Entry(archived.id, habit.created + 1, 1))
        )
        val rows = Domain.summary(backup, wednesday, 2)
        assertEquals(listOf(habit, archived), rows.map { it.first })
        assertEquals(3, rows.sumOf { it.second.planned })
        assertEquals(1, rows.sumOf { it.second.done })
    }
}
