package ru.itzt.ritm

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BackupTest {
    private val day = LocalDate.of(2024, 11, 4).toEpochDay()
    private val backup = Backup(habits = listOf(Habit(id = "h", name = "Читать; книгу", created = day)), rules = listOf(Rule("h", day)), entries = listOf(Entry("h", day, 1)))
    @Test fun roundTrip() { assertEquals(backup, BackupCodec.decode(BackupCodec.encode(backup))) }
    @Test(expected = IllegalArgumentException::class) fun versionRejected() { BackupCodec.validate(backup.copy(version = 9)) }
    @Test(expected = IllegalArgumentException::class) fun duplicateHabitRejected() { BackupCodec.validate(backup.copy(habits = backup.habits + backup.habits)) }
    @Test(expected = IllegalArgumentException::class) fun orphanEntryRejected() { BackupCodec.validate(backup.copy(entries = listOf(Entry("missing", day, 1)))) }
    @Test(expected = IllegalArgumentException::class) fun duplicateEntryRejected() { BackupCodec.validate(backup.copy(entries = backup.entries + backup.entries)) }
    @Test(expected = IllegalArgumentException::class) fun missingInitialRuleRejected() { BackupCodec.validate(backup.copy(rules = emptyList())) }
    @Test(expected = IllegalArgumentException::class) fun zeroTargetRejected() { BackupCodec.validate(backup.copy(rules = listOf(Rule("h", day, target = 0)))) }
    @Test(expected = IllegalArgumentException::class) fun futureEntryRejected() { BackupCodec.validate(backup.copy(entries = listOf(Entry("h", LocalDate.now().plusDays(1).toEpochDay(), 1)))) }
    @Test fun csvEscapesDelimiter() { assertTrue(BackupCodec.csv(backup).contains("\"Читать; книгу\"")) }
    @Test fun csvEscapesQuotes() { assertTrue(BackupCodec.csv(backup.copy(habits = listOf(backup.habits[0].copy(name = "Читать \"книгу\"")))).contains("\"\"книгу\"\"")) }
}
