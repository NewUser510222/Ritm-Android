package ru.itzt.ritm

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.*
import java.time.*

object Reminders {
    private fun pending(context: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setData(android.net.Uri.parse("ritm://habit/$id")).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun cancel(context: Context, id: String) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, id))
        dismiss(context, id)
    }
    fun dismiss(context: Context, id: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(id, 1)
    }
    fun schedule(context: Context, habit: Habit, rules: List<Rule>) {
        context.getSystemService(AlarmManager::class.java)?.cancel(pending(context, habit.id))
        val minute = habit.reminder ?: return dismiss(context, habit.id)
        if (habit.archivedOn != null) return
        val now = ZonedDateTime.now()
        for (offset in 0L..7L) {
            val day = now.toLocalDate().plusDays(offset)
            if (!Domain.scheduled(habit, rules, day)) continue
            val time = day.atTime(minute / 60, minute % 60).atZone(now.zone)
            if (time.isAfter(now)) {
                context.getSystemService(AlarmManager::class.java)?.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, time.toInstant().toEpochMilli(), pending(context, habit.id))
                return
            }
        }
    }
    suspend fun all(context: Context) {
        val dao = (context.applicationContext as RitmApp).repository.dao
        val rules = dao.allRules()
        dao.allHabits().forEach { schedule(context, it, rules.filter { r -> r.habitId == it.id }) }
    }
}
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { try { Reminders.all(context) } finally { pending.finish() } }
    }
}
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = (context.applicationContext as RitmApp).repository.dao
                val habit = dao.habit(id) ?: return@launch
                val rules = dao.rulesFor(id)
                val today = LocalDate.now()
                val entries = mapOf(today.toEpochDay() to (dao.entry(id, today.toEpochDay())?.amount ?: 0))
                if (habit.archivedOn == null && habit.reminder != null && Domain.scheduled(habit, rules, today) && !Domain.complete(rules, entries, today)) {
                    val manager = context.getSystemService(NotificationManager::class.java) ?: return@launch
                    manager.createNotificationChannel(NotificationChannel("habits", "Привычки", NotificationManager.IMPORTANCE_DEFAULT))
                    if (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                        manager.notify(id, 1, Notification.Builder(context, "habits")
                            .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(habit.name)
                            .setContentText("Сегодня ещё можно выполнить привычку")
                            .setContentIntent(open).setAutoCancel(true).build())
                    }
                }
                Reminders.schedule(context, habit, rules)
            } finally { pending.finish() }
        }
    }
}
