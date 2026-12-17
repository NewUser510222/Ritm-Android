package ru.itzt.ritm

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.app.TimePickerDialog
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RitmScreen() }
    }
}
private val colors = listOf(Color(0xFF315C50), Color(0xFF405A91), Color(0xFF8A453C), Color(0xFF6D4A88))
private val nightColors = listOf(Color(0xFFA8D6C1), Color(0xFFB7CCFF), Color(0xFFFFB4A7), Color(0xFFE0BDFA))
private val dayNames = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val russian = Locale.forLanguageTag("ru")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RitmScreen(vm: RitmViewModel = viewModel()) {
    val data by vm.data.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", 0) }
    var dark by rememberSaveable { mutableStateOf(prefs.getBoolean("dark", false)) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingArchive by rememberSaveable { mutableStateOf<String?>(null) }
    var restoreConfirm by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    var amountId by rememberSaveable { mutableStateOf<String?>(null) }
    var amountDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var notificationsDenied by rememberSaveable { mutableStateOf(false) }
    val schedules = remember(data.rules) { data.rules.groupBy { it.habitId } }
    val history = remember(data.entries) {
        data.entries.groupBy { it.habitId }.mapValues { (_, rows) -> rows.associate { it.day to it.amount } }
    }
    fun mark(habit: Habit, day: LocalDate) {
        val target = Domain.rule(schedules[habit.id].orEmpty(), day)?.target ?: return
        if (target == 1) vm.mark(habit.id, day)
        else {
            amountDay = day.toEpochDay()
            amountId = habit.id
        }
    }
    BackHandler(enabled = selected != null || tab != 0) {
        if (selected != null) selected = null else tab = 0
    }
    LaunchedEffect(Unit) { while (true) { today = LocalDate.now(); delay(15000) } }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { it?.let { vm.export(it, false) } }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { it?.let { vm.export(it, true) } }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreConfirm = it }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsDenied = !it }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(
        primary = nightColors[0], onPrimary = Color(0xFF103A30),
        secondaryContainer = Color(0xFF315C50), onSecondaryContainer = Color.White,
        background = Color(0xFF101714), surface = Color(0xFF101714),
        surfaceContainer = Color(0xFF1E2B26), surfaceContainerHighest = Color(0xFF23332D)
    ) else lightColorScheme(
        primary = colors[0], background = Color(0xFFF5F7F2), surface = Color(0xFFF5F7F2),
        surfaceContainer = Color.White, surfaceContainerHighest = Color.White,
        secondaryContainer = Color(0xFFC9EDDB), onSecondaryContainer = Color(0xFF133C31)
    )) {
        Scaffold(topBar = { TopAppBar(title = { Text("Ритм") }, actions = {
            TextButton(onClick = { dark = !dark; prefs.edit().putBoolean("dark", dark).apply() }) { Text(if (dark) "Светлая тема" else "Тёмная тема") }
        }) }, bottomBar = {
            NavigationBar { listOf("Сегодня", "Привычки", "Итоги", "Данные").forEachIndexed { index, label ->
                NavigationBarItem(selected = tab == index, onClick = { tab = index; selected = null }, icon = { Text(listOf("○", "✓", "%", "↗")[index]) }, label = { Text(label) })
            } }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (notificationsDenied) {
                    TextButton(onClick = { notificationsDenied = false }) {
                        Text("Уведомления отключены. Разрешите их в настройках Android. Закрыть")
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                message?.let { text -> TextButton(onClick = vm::dismiss) { Text(text + " Закрыть") } }
                val h = data.habits.find { it.id == selected }
                if (h != null) {
                    Detail(h, data, today, busy, onBack = { selected = null }, onMark = { mark(h, it) }, onResume = { vm.resume(h.id) },
                        onEdit = { editor = h.id }, onArchive = { pendingArchive = h.id }, onDelete = { pendingDelete = h.id })
                } else when (tab) {
                    2 -> Statistics(data, today) { selected = it }
                    3 -> Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Данные на устройстве", style = MaterialTheme.typography.headlineSmall)
                        Text("Регистрация не нужна. Сохраните JSON перед удалением приложения или переносом на другой телефон.")
                        Button(enabled = !busy, onClick = { jsonExport.launch("ritm-$today.json") }) { Text("Сохранить резервную копию") }
                        OutlinedButton(enabled = !busy, onClick = { csvExport.launch("ritm-$today.csv") }) { Text("Экспорт отметок в CSV") }
                        OutlinedButton(enabled = !busy, onClick = { importFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("Восстановить из JSON") }
                        Text("Восстановление заменяет все привычки и отметки. CSV предназначен для просмотра, восстановление из CSV не поддерживается.")
                        Text("Напоминания может задерживать режим энергосбережения Android. После принудительной остановки снова откройте приложение.")
                    }
                    else -> {
                        val visible = data.habits.filter { habit -> if (tab == 1) true else habit.archivedOn == null && Domain.scheduled(habit, schedules[habit.id].orEmpty(), today) }
                        val completed = visible.count { habit -> Domain.complete(schedules[habit.id].orEmpty(), history[habit.id].orEmpty(), today) }
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Text(if (tab == 0) today.format(DateTimeFormatter.ofPattern("d MMMM, EEEE", russian)) else "Все привычки", style = MaterialTheme.typography.headlineSmall)
                                if (tab == 0 && visible.isNotEmpty()) {
                                    Text("Выполнено $completed из ${visible.size}", Modifier.padding(vertical = 8.dp))
                                    LinearProgressIndicator(progress = { completed.toFloat() / visible.size },
                                        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp))
                                }
                                Button(enabled = !busy, onClick = { editor = "" }) { Text("Добавить привычку") }
                            }
                            if (visible.isEmpty()) item { Text(if (tab == 0) "На сегодня привычек нет. Добавьте привычку или проверьте её расписание." else "Создайте первую привычку.") }
                            items(visible, key = { it.id }) { habit ->
                                val rules = schedules[habit.id].orEmpty()
                                val entries = history[habit.id].orEmpty()
                                val target = Domain.rule(rules, today)?.target ?: 1
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(habit.icon + " " + habit.name, style = MaterialTheme.typography.titleLarge, color = if (dark) nightColors[habit.color] else colors[habit.color])
                                        if (habit.archivedOn != null) Text("В архиве")
                                        else {
                                            val metrics = remember(habit, rules, entries, today) {
                                                Domain.metrics(habit, rules, entries, today)
                                            }
                                            Text("Текущая серия · ${metrics.current}")
                                            Domain.rule(rules, today)?.let { rule ->
                                                Text(if (rule.days == 127) "Каждый день" else
                                                    dayNames.filterIndexed { i, _ -> rule.days and (1 shl i) != 0 }.joinToString(" · "))
                                            }
                                            habit.reminder?.let { Text("Напоминание %02d:%02d".format(it / 60, it % 60)) }
                                        }
                                        if (habit.archivedOn == null && Domain.scheduled(habit, rules, today)) {
                                            val count = entries[today.toEpochDay()] ?: 0
                                            if (target > 1) {
                                                LinearProgressIndicator(progress = { (count.toFloat() / target).coerceAtMost(1f) },
                                                    modifier = Modifier.fillMaxWidth())
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (count < target) Button(enabled = !busy, onClick = { vm.mark(habit.id, today) }) { Text("+1") }
                                                    OutlinedButton(enabled = !busy, onClick = { mark(habit, today) }) {
                                                        Text("$count из $target · Изменить")
                                                    }
                                                }
                                            } else {
                                                Button(enabled = !busy, onClick = { mark(habit, today) }) {
                                                    Text(if (count > 0) "Выполнено. Отменить" else "Отметить")
                                                }
                                            }
                                        }
                                        TextButton(onClick = { selected = habit.id }) { Text("Календарь и настройки") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        data.habits.find { it.id == amountId }?.let { habit ->
            val day = LocalDate.ofEpochDay(amountDay)
            Domain.rule(schedules[habit.id].orEmpty(), day)?.let { rule ->
                AmountEditor(habit, day, rule.target, history[habit.id]?.get(amountDay) ?: 0,
                    dismiss = { amountId = null }) { amount ->
                    vm.mark(habit.id, day, amount)
                    amountId = null
                }
            }
        }
        editor?.let { id ->
            val existing = if (id.isEmpty()) null else data.habits.find { it.id == id }
            HabitEditor(existing, existing?.let { Domain.rule(data.rules.filter { r -> r.habitId == it.id }, today) },
                onDismiss = { editor = null }, onSave = { habit, days, target ->
                    vm.save(habit, days, target); editor = null
                    if (habit.reminder != null && Build.VERSION.SDK_INT >= 33) notification.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
        }
        pendingDelete?.let { id -> Confirm("Удалить привычку и всю историю?", "Данные нельзя восстановить без резервной копии.", { pendingDelete = null }) { vm.delete(id); selected = null; pendingDelete = null } }
        pendingArchive?.let { id -> Confirm("Перенести привычку в архив?", "История сохранится. Привычка исчезнет с экрана сегодня. Напоминание отключится. Вернуть привычку можно в её настройках.", { pendingArchive = null }) { vm.archive(id); pendingArchive = null; selected = null } }
        restoreConfirm?.let { uri -> Confirm("Заменить текущие данные?", "Все привычки и отметки заменятся данными выбранной копии. Сначала сохраните текущую копию.", { restoreConfirm = null }) { vm.restore(uri); selected = null; restoreConfirm = null } }
    }
}

@Composable
private fun Confirm(title: String, text: String, dismiss: () -> Unit, accept: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = accept) { Text("Подтвердить") } }, dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } })
}

@Composable
private fun ToggleButton(active: Boolean, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { selected = active }
    ) {
        Box(contentAlignment = Alignment.Center) { Text(label) }
    }
}

@Composable
private fun HabitEditor(existing: Habit?, rule: Rule?, onDismiss: () -> Unit, onSave: (Habit, Int, Int) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var days by rememberSaveable { mutableIntStateOf(rule?.days ?: 127) }
    var target by rememberSaveable { mutableStateOf((rule?.target ?: 1).toString()) }
    var color by rememberSaveable { mutableIntStateOf(existing?.color ?: 0) }
    var icon by rememberSaveable { mutableStateOf(existing?.icon ?: "●") }
    var reminder by rememberSaveable { mutableStateOf(existing?.reminder) }
    val context = LocalContext.current
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Новая привычка" else "Изменить привычку") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(50) }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(value = target, onValueChange = { target = it.filter(Char::isDigit).take(3) }, label = { Text("Цель за день") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Text("Дни недели", style = MaterialTheme.typography.titleSmall)
                for (week in dayNames.withIndex().chunked(4)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { (i, label) ->
                            val mask = 1 shl i
                            ToggleButton(days and mask != 0, label, { days = days xor mask })
                        }
                    }
                }
                if (days == 0) Text("Выберите хотя бы один день", color = MaterialTheme.colorScheme.error)
                Text("Значок", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("●", "◆", "★", "✓").forEach { x ->
                        ToggleButton(icon == x, x, { icon = x })
                    }
                }
                Text("Цвет", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Зелёный", "Синий", "Красный", "Фиолетовый").forEachIndexed { i, label ->
                        Surface(
                            onClick = { color = i },
                            color = colors[i], contentColor = Color.White,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.size(48.dp).semantics {
                                contentDescription = label
                                selected = color == i
                            }
                        ) {
                            Box(contentAlignment = Alignment.Center) { if (color == i) Text("✓") }
                        }
                    }
                }
                TextButton(onClick = { TimePickerDialog(context, { _, h, m -> reminder = h * 60 + m }, reminder?.div(60) ?: 20, reminder?.rem(60) ?: 0, true).show() }) {
                    Text(reminder?.let { "Напоминание %02d:%02d".format(it / 60, it % 60) } ?: "Включить напоминание")
                }
                if (reminder != null) TextButton(onClick = { reminder = null }) { Text("Отключить напоминание") }
                if (existing != null) Text("Новое расписание и цель действуют с сегодняшнего дня. Прошлые дни сохраняют прежние правила.")
            }
        }, confirmButton = { TextButton(enabled = name.trim().isNotEmpty() && days != 0 && (target.toIntOrNull() ?: 0) in 1..999,
            onClick = { onSave((existing ?: Habit(name = name)).copy(name = name, color = color, icon = icon, reminder = reminder), days, target.toInt()) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}

@Composable
private fun Detail(h: Habit, data: Backup, today: LocalDate, busy: Boolean, onBack: () -> Unit,
                   onMark: (LocalDate) -> Unit, onResume: () -> Unit, onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit) {
    var monthText by rememberSaveable(h.id) { mutableStateOf(YearMonth.from(today).toString()) }
    var period by rememberSaveable(h.id) { mutableIntStateOf(30) }
    val month = YearMonth.parse(monthText)
    val rules = data.rules.filter { it.habitId == h.id }
    val entries = data.entries.filter { it.habitId == h.id }.associate { it.day to it.amount }
    val metrics = Domain.metrics(h, rules, entries, today, today.minusDays(period - 1L))
    Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onBack) { Text("Назад") }
        Text(h.icon + " " + h.name, style = MaterialTheme.typography.headlineSmall)
        if (h.archivedOn == null) {
            OutlinedButton(enabled = !busy, onClick = onEdit) { Text("Изменить") }
            OutlinedButton(enabled = !busy, onClick = onArchive) { Text("В архив") }
        } else {
            OutlinedButton(enabled = !busy, onClick = onResume) { Text("Вернуть из архива") }
        }
        TextButton(enabled = !busy, onClick = onDelete) { Text("Удалить привычку") }
        Text("Текущая серия ${metrics.current}. Лучшая серия ${metrics.best}.")
        PeriodPicker(period) { period = it }
        Text("За $period дней выполнено ${metrics.done} из ${metrics.planned}, ${metrics.percent}%")
        LinearProgressIndicator(progress = { metrics.percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            TextButton(enabled = month > YearMonth.from(LocalDate.ofEpochDay(h.created)), onClick = { monthText = month.minusMonths(1).toString() }) { Text("Раньше") }
            Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", russian)), Modifier.padding(top = 12.dp))
            TextButton(enabled = month < YearMonth.from(today), onClick = { monthText = month.plusMonths(1).toString() }) { Text("Позже") }
        }
        Text("Нажмите на дату, чтобы изменить отметку.")
        // Вертикальный календарь сохраняет зоны нажатия при крупном шрифте.
        for (d in 1..month.lengthOfMonth()) {
            val day = month.atDay(d)
            val planned = Domain.scheduled(h, rules, day)
            val done = Domain.complete(rules, entries, day)
            val target = Domain.rule(rules, day)?.target ?: 1
            val status = when {
                day > today -> "будущий день"
                !planned -> "вне расписания"
                target > 1 -> "${entries[day.toEpochDay()] ?: 0} из $target"
                done -> "выполнено"
                day == today -> "ожидает"
                else -> "не выполнено"
            }
            OutlinedButton(enabled = !busy && day <= today && planned, onClick = { onMark(day) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(day.format(DateTimeFormatter.ofPattern("d MMM, EEE", russian)) + ", " + status)
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
