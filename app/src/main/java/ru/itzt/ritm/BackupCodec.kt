package ru.itzt.ritm

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

object BackupCodec {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = false }
    fun encode(backup: Backup): String = json.encodeToString(backup)
    fun decode(text: String): Backup = json.decodeFromString<Backup>(text).also { validate(it) }
    fun validate(b: Backup, today: LocalDate = LocalDate.now()) {
        require(b.version == 1) { "Неподдерживаемая версия копии" }
        require(b.habits.size <= 500 && b.rules.size <= 20000 && b.entries.size <= 1000000)
        val first = LocalDate.of(2000, 1, 1).toEpochDay()
        val last = today.toEpochDay()
        require(b.habits.map { it.id }.toSet().size == b.habits.size)
        require(b.rules.map { it.habitId to it.since }.toSet().size == b.rules.size)
        require(b.entries.map { it.habitId to it.day }.toSet().size == b.entries.size)
        val habits = b.habits.associateBy { it.id }
        val schedules = b.rules.groupBy { it.habitId }
        for (h in b.habits) {
            require(h.id.length in 1..100 && h.name.trim().length in 1..50)
            require(h.color in 0..3 && h.icon in listOf("●", "◆", "★", "✓"))
            require(h.created in first..last && (h.archivedOn == null || h.archivedOn in h.created..last + 1))
            require(h.reminder == null || h.reminder in 0..1439)
            val schedule = requireNotNull(schedules[h.id]).sortedBy { it.since }
            require(schedule.first().since == h.created && schedule.first().days != 0)
            require(schedule.last().days != 0)
        }
        for (r in b.rules) {
            val h = requireNotNull(habits[r.habitId])
            require(r.since in h.created..last && r.days in 0..127 && r.target in 1..999)
        }
        for (e in b.entries) {
            val h = requireNotNull(habits[e.habitId])
            require(e.day in h.created..last && e.amount in 1..999)
        }
    }
    private fun quote(value: Any): String = "\"" + value.toString().replace("\"", "\"\"") + "\""
    fun csv(b: Backup): String {
        val names = b.habits.associate { it.id to it.name }
        return "habit_id;name;date;amount\r\n" + b.entries.sortedWith(compareBy({ it.habitId }, { it.day }))
            .joinToString("\r\n") { listOf(it.habitId, names[it.habitId].orEmpty(), LocalDate.ofEpochDay(it.day), it.amount).joinToString(";") { x -> quote(x) } }
    }
}
