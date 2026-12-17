package ru.itzt.ritm

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RepositoryTest {
    private lateinit var db: RitmDatabase
    private lateinit var repo: Repository
    private val today = LocalDate.of(2024, 11, 6)
    private val h = Habit(id = "h", name = "Чтение", created = today.minusDays(2).toEpochDay())
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RitmDatabase::class.java).allowMainThreadQueries().build()
        repo = Repository(db)
    }
    @After fun close() { db.close() }
    @Test fun toggleAndUndo() = runBlocking {
        repo.save(h, 127, 1, today); repo.mark(h.id, today, today = today)
        assertEquals(1, repo.dao.allEntries().size)
        repo.mark(h.id, today, today = today); assertTrue(repo.dao.allEntries().isEmpty())
    }
    @Test fun deleteCascades() = runBlocking {
        repo.save(h, 127, 1, today); repo.mark(h.id, today, today = today); repo.dao.delete(h.id)
        assertTrue(repo.dao.allEntries().isEmpty()); assertTrue(repo.dao.allRules().isEmpty())
    }
    @Test fun invalidRestorePreservesDatabase() = runBlocking {
        repo.save(h, 127, 1, today)
        try { repo.restore(Backup(version = 9, habits = emptyList(), rules = emptyList(), entries = emptyList())); fail() } catch (_: IllegalArgumentException) { }
        assertEquals(h, repo.dao.habit(h.id))
    }
    @Test fun changingScheduleKeepsOldRule() = runBlocking {
        repo.save(h, 127, 1, today.minusDays(2)); repo.save(h, 64, 8, today)
        assertEquals(2, repo.dao.allRules().size)
        assertEquals(1, Domain.rule(repo.dao.allRules(), today.minusDays(1))?.target)
    }
    @Test fun restoringReplacesAllData() = runBlocking {
        repo.save(h, 127, 1, today); val copy = repo.snapshot()
        repo.dao.delete(h.id); repo.restore(copy); assertEquals(copy, repo.snapshot())
    }
    @Test fun futureMarkFails() = runBlocking {
        repo.save(h, 127, 1, today)
        try { repo.mark(h.id, today.plusDays(1), today = today); fail() } catch (_: IllegalArgumentException) { }
        assertTrue(repo.dao.allEntries().isEmpty())
    }
    @Test fun archiveGapDoesNotCountAsMissed() = runBlocking {
        repo.save(h, 127, 3, today)
        repo.mark(h.id, today, amount = 3, today = today)
        repo.archive(h.id, today)
        val returned = today.plusDays(5)
        repo.resume(h.id, returned)
        val copy = BackupCodec.decode(BackupCodec.encode(repo.snapshot()))
        val active = copy.habits.single()
        assertNull(active.archivedOn)
        assertFalse(Domain.scheduled(active, copy.rules, today.plusDays(1)))
        assertTrue(Domain.scheduled(active, copy.rules, returned))
        assertEquals(3, Domain.rule(copy.rules, returned)?.target)
        val m = Domain.metrics(active, copy.rules, copy.entries.associate { it.day to it.amount }, returned, today)
        assertEquals(Metrics(1, 1, 1, 2), m)
    }

    @Test fun immediateReturnKeepsRules() = runBlocking {
        repo.save(h, 21, 8, today)
        val initial = repo.snapshot()
        repo.archive(h.id, today)
        repo.resume(h.id, today)
        assertEquals(initial, repo.snapshot())
    }

    @Test fun correctPartialProgressAndReset() = runBlocking {
        repo.save(h, 127, 100, today)
        val yesterday = today.minusDays(1)
        repo.mark(h.id, yesterday, today = today, amount = 72)
        repo.mark(h.id, yesterday, today = today)
        assertEquals(73, repo.dao.allEntries().single().amount)
        repo.mark(h.id, yesterday, today = today, amount = 0)
        assertTrue(repo.dao.allEntries().isEmpty())
    }

    @Test fun invalidProgressKeepsExistingValue() = runBlocking {
        repo.save(h, 127, 8, today)
        repo.mark(h.id, today, today = today, amount = 4)
        assertTrue(runCatching { repo.mark(h.id, today, today = today, amount = 1000) }.isFailure)
        assertEquals(4, repo.dao.allEntries().single().amount)
    }
}
