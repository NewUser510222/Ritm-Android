package ru.itzt.ritm

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun PeriodPicker(period: Int, select: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(7, 30, 365).forEach { days ->
            FilterChip(selected = period == days, onClick = { select(days) },
                label = { Text("$days дней") })
        }
    }
}

@Composable
fun Statistics(data: Backup, today: LocalDate, open: (String) -> Unit) {
    var period by rememberSaveable { mutableIntStateOf(30) }
    val rows by produceState<List<Pair<Habit, Metrics>>?>(null, data, today, period) {
        value = null
        value = withContext(Dispatchers.Default) { Domain.summary(data, today, period) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Итоги", style = MaterialTheme.typography.headlineSmall)
            PeriodPicker(period) { period = it }
        }
        val stats = rows
        when {
            stats == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            stats.isEmpty() -> item { Text("На этот период нет запланированных привычек.") }
            else -> {
                val total = stats.sumOf { it.second.planned }
                val done = stats.sumOf { it.second.done }
                item {
                    Text("${100 * done / total}%", style = MaterialTheme.typography.displaySmall)
                    Text("Выполнено $done из $total по расписанию")
                    LinearProgressIndicator(progress = { done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp))
                }
                items(stats, key = { it.first.id }) { (habit, metrics) ->
                    Card(onClick = { open(habit.id) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${habit.icon} ${habit.name}", style = MaterialTheme.typography.titleLarge)
                            if (habit.archivedOn != null) Text("В архиве")
                            Text("${metrics.done} из ${metrics.planned} · ${metrics.percent}%")
                            LinearProgressIndicator(progress = { metrics.done.toFloat() / metrics.planned },
                                modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}
