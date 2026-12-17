package ru.itzt.ritm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.KeyboardType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun AmountEditor(habit: Habit, day: LocalDate, target: Int, amount: Int,
                 dismiss: () -> Unit, save: (Int) -> Unit) {
    var value by rememberSaveable(habit.id, day.toEpochDay()) {
        mutableStateOf(if (amount == 0) "" else amount.toString())
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(habit.name) },
        text = {
            Column {
                Text(day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))))
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Выполнено, цель $target") },
                    supportingText = { Text("Введите 0, чтобы снять отметку.") }
                )
                TextButton(onClick = { save(target) }) { Text("Отметить всю цель") }
            }
        },
        confirmButton = {
            TextButton(enabled = value.toIntOrNull() != null, onClick = { save(value.toInt()) }) {
                Text("Сохранить")
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Отмена") } }
    )
}
