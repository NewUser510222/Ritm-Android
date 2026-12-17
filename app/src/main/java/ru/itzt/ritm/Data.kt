package ru.itzt.ritm

import android.app.Application
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.UUID

@Serializable
@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String, val icon: String = "●", val color: Int = 0,
    val created: Long = LocalDate.now().toEpochDay(),
    val archivedOn: Long? = null, val reminder: Int? = null
)
@Serializable
@Entity(tableName = "rules", primaryKeys = ["habitId", "since"],
    foreignKeys = [ForeignKey(entity = Habit::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("habitId")])
data class Rule(val habitId: String, val since: Long, val days: Int = 127, val target: Int = 1)
@Serializable
@Entity(tableName = "entries", primaryKeys = ["habitId", "day"],
    foreignKeys = [ForeignKey(entity = Habit::class, parentColumns = ["id"], childColumns = ["habitId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("habitId")])
data class Entry(val habitId: String, val day: Long, val amount: Int)
@Serializable
data class Backup(val version: Int = 1, val habits: List<Habit>, val rules: List<Rule>, val entries: List<Entry>)

@Dao
interface RitmDao {
    @Query("SELECT * FROM habits ORDER BY created, name") fun habits(): Flow<List<Habit>>
    @Query("SELECT * FROM rules") fun rules(): Flow<List<Rule>>
    @Query("SELECT * FROM entries") fun entries(): Flow<List<Entry>>
    @Query("SELECT * FROM habits") suspend fun allHabits(): List<Habit>
    @Query("SELECT * FROM rules") suspend fun allRules(): List<Rule>
    @Query("SELECT * FROM rules WHERE habitId = :id ORDER BY since") suspend fun rulesFor(id: String): List<Rule>
    @Query("SELECT * FROM entries") suspend fun allEntries(): List<Entry>
    @Query("SELECT * FROM habits WHERE id = :id") suspend fun habit(id: String): Habit?
    @Query("SELECT * FROM entries WHERE habitId = :id AND day = :day") suspend fun entry(id: String, day: Long): Entry?
    @Upsert suspend fun save(habit: Habit)
    @Upsert suspend fun save(rule: Rule)
    @Upsert suspend fun save(entry: Entry)
    @Query("DELETE FROM entries WHERE habitId = :id AND day = :day") suspend fun clearEntry(id: String, day: Long)
    @Query("DELETE FROM habits WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM habits") suspend fun clear()
}
@Database(entities = [Habit::class, Rule::class, Entry::class], version = 1, exportSchema = true)
abstract class RitmDatabase : RoomDatabase() { abstract fun dao(): RitmDao }
class RitmApp : Application() {
    val db: RitmDatabase by lazy { Room.databaseBuilder(this, RitmDatabase::class.java, "ritm.db").build() }
    val repository by lazy { Repository(db) }
}
class Repository(private val db: RitmDatabase) {
    val dao = db.dao()
    suspend fun save(habit: Habit, days: Int, target: Int, today: LocalDate = LocalDate.now()) {
        require(habit.name.trim().length in 1..50 && days in 1..127 && target in 1..999)
        require(habit.color in 0..3 && habit.icon in listOf("●", "◆", "★", "✓"))
        require(habit.reminder == null || habit.reminder in 0..1439)
        db.withTransaction {
            val old = dao.habit(habit.id)
            require(old == null || (old.archivedOn == null && old.created == habit.created))
            dao.save(habit.copy(name = habit.name.trim()))
            val rules = dao.rulesFor(habit.id)
            val current = Domain.rule(rules, today)
            if (old == null || current?.days != days || current?.target != target) {
                dao.save(Rule(habit.id, if (old == null) habit.created else today.toEpochDay(), days, target))
            }
        }
    }
    suspend fun mark(id: String, day: LocalDate, whole: Boolean = false, today: LocalDate = LocalDate.now(), amount: Int? = null) {
        require(!day.isAfter(today))
        db.withTransaction {
            val habit = requireNotNull(dao.habit(id))
            val rules = dao.rulesFor(id)
            require(Domain.scheduled(habit, rules, day))
            val target = requireNotNull(Domain.rule(rules, day)).target
            val before = dao.entry(id, day.toEpochDay())?.amount ?: 0
            val after = amount ?: when {
                before >= target -> 0
                whole -> target
                else -> before + 1
            }
            require(after in 0..999)
            if (after == 0) dao.clearEntry(id, day.toEpochDay()) else dao.save(Entry(id, day.toEpochDay(), after))
        }
    }
    suspend fun archive(id: String, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val habit = requireNotNull(dao.habit(id))
        require(habit.archivedOn == null)
        dao.save(habit.copy(archivedOn = today.plusDays(1).toEpochDay(), reminder = null))
    }

    suspend fun resume(id: String, today: LocalDate = LocalDate.now()) = db.withTransaction {
        val habit = requireNotNull(dao.habit(id))
        val pause = requireNotNull(habit.archivedOn)
        if (pause < today.toEpochDay()) {
            val previous = dao.rulesFor(id).last { it.days != 0 }
            // Нулевая маска исключает дни в архиве из статистики.
            dao.save(previous.copy(since = pause, days = 0))
            dao.save(previous.copy(since = today.toEpochDay()))
        }
        dao.save(habit.copy(archivedOn = null))
    }

    suspend fun snapshot(): Backup = db.withTransaction { Backup(habits = dao.allHabits(), rules = dao.allRules(), entries = dao.allEntries()) }
    suspend fun restore(backup: Backup) {
        BackupCodec.validate(backup)
        db.withTransaction {
            dao.clear()
            backup.habits.forEach { dao.save(it) }
            backup.rules.forEach { dao.save(it) }
            backup.entries.forEach { dao.save(it) }
        }
    }
}
