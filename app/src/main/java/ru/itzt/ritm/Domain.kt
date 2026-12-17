package ru.itzt.ritm

import java.time.LocalDate

object Domain {
    fun rule(rules: List<Rule>, day: LocalDate): Rule? = rules
        .asSequence().filter { it.since <= day.toEpochDay() }.maxByOrNull { it.since }

    fun scheduled(habit: Habit, rules: List<Rule>, day: LocalDate): Boolean {
        val epoch = day.toEpochDay()
        if (epoch < habit.created || (habit.archivedOn != null && epoch >= habit.archivedOn)) return false
        val rule = rule(rules, day) ?: return false
        return rule.days and (1 shl (day.dayOfWeek.value - 1)) != 0
    }

    fun complete(rules: List<Rule>, entries: Map<Long, Int>, day: LocalDate): Boolean =
        (entries[day.toEpochDay()] ?: 0) >= (rule(rules, day)?.target ?: Int.MAX_VALUE)

    fun summary(data: Backup, today: LocalDate, period: Int): List<Pair<Habit, Metrics>> {
        require(period > 0)
        val start = today.minusDays(period - 1L)
        val schedules = data.rules.groupBy { it.habitId }
        val entries = data.entries.groupBy { it.habitId }
        return data.habits.mapNotNull { habit ->
            val marks = entries[habit.id].orEmpty().associate { it.day to it.amount }
            val result = metrics(habit, schedules[habit.id].orEmpty(), marks, today, start)
            if (result.planned == 0) null else habit to result
        }
    }

    fun metrics(habit: Habit, rules: List<Rule>, entries: Map<Long, Int>, today: LocalDate,
                from: LocalDate = LocalDate.ofEpochDay(habit.created)): Metrics {
        var run = 0
        var best = 0
        var done = 0
        var planned = 0
        var day = LocalDate.ofEpochDay(habit.created)
        val schedule = rules.sortedBy { it.since }
        var index = -1
        while (!day.isAfter(today) && day.toEpochDay() < (habit.archivedOn ?: Long.MAX_VALUE)) {
            while (index < schedule.lastIndex && schedule[index + 1].since <= day.toEpochDay()) index++
            val active = schedule.getOrNull(index)
            if (active != null && active.days and (1 shl (day.dayOfWeek.value - 1)) != 0) {
                val complete = (entries[day.toEpochDay()] ?: 0) >= active.target
                if (complete) { run++; best = maxOf(best, run) }
                else if (day != today) run = 0
                if (!day.isBefore(from)) { planned++; if (complete) done++ }
            }
            day = day.plusDays(1)
        }
        return Metrics(run, best, done, planned)
    }
}
data class Metrics(val current: Int, val best: Int, val done: Int, val planned: Int) {
    val percent: Int get() = if (planned == 0) 0 else (100.0 * done / planned).toInt()
}
