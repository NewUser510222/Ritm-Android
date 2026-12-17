package ru.itzt.ritm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalDate

private const val MAX_BACKUP_BYTES = 32 * 1024 * 1024

class RitmViewModel(app: Application) : AndroidViewModel(app) {
    private val context = getApplication<RitmApp>()
    private val repo = context.repository
    val data = combine(repo.dao.habits(), repo.dao.rules(), repo.dao.entries()) { h, r, e -> Backup(habits = h, rules = r, entries = e) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Backup(habits = emptyList(), rules = emptyList(), entries = emptyList()))
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val lock = kotlinx.coroutines.sync.Mutex()
    init { action { Reminders.all(context) } }
    fun dismiss() { _message.value = null }
    private fun action(block: suspend () -> Unit) {
        viewModelScope.launch {
            lock.lock()
            _busy.value = true
            try { withContext(Dispatchers.IO) { block() } }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _message.value = "Операция не выполнена. Проверьте данные и доступ к файлу." }
            finally { _busy.value = false; lock.unlock() }
        }
    }
    fun save(h: Habit, days: Int, target: Int) = action {
        repo.save(h, days, target)
        Reminders.schedule(context, h, repo.dao.rulesFor(h.id))
    }
    fun mark(id: String, date: LocalDate, amount: Int? = null) = action {
        repo.mark(id, date, amount = amount)
        if (date == LocalDate.now()) {
            val value = repo.dao.entry(id, date.toEpochDay())?.amount ?: 0
            val target = Domain.rule(repo.dao.rulesFor(id), date)?.target ?: return@action
            if (value >= target) Reminders.dismiss(context, id)
        }
    }
    fun resume(id: String) = action { repo.resume(id) }
    fun archive(id: String) = action { repo.archive(id); Reminders.cancel(context, id) }
    fun delete(id: String) = action { repo.dao.delete(id); Reminders.cancel(context, id) }
    fun export(uri: Uri, csv: Boolean) = action {
        val b = repo.snapshot()
        if (!csv) BackupCodec.validate(b)
        val text = if (csv) BackupCodec.csv(b) else BackupCodec.encode(b)
        require(csv || text.toByteArray().size <= MAX_BACKUP_BYTES)
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        _message.value = "Файл сохранён"
    }
    fun restore(uri: Uri) = action {
        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(output.size() + n <= MAX_BACKUP_BYTES)
                output.write(buffer, 0, n)
            }
            output.toByteArray()
        }
        val backup = BackupCodec.decode(bytes.toString(Charsets.UTF_8))
        val old = repo.dao.allHabits()
        repo.restore(backup)
        old.forEach { Reminders.cancel(context, it.id) }
        Reminders.all(context)
        _message.value = "Резервная копия восстановлена"
    }
}
