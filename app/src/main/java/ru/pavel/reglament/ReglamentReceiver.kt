package ru.pavel.reglament

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.Calendar

class ReglamentReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = ReglamentStorage.load(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        when (intent.action) {
            ACTION_DONE -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                nm.cancel(taskId.toInt())
                val updated = data.tasks.mapNotNull { t ->
                    if (t.id == taskId) {
                        if (t.periodUnit == PeriodUnit.ONCE) null
                        else t.copy(nextDate = ReglamentDate.nextCycleDate(t.periodValue, t.periodUnit))
                    } else t
                }
                val newData = data.copy(tasks = updated)
                ReglamentStorage.save(context, newData)
                ReglamentNotifier.refreshAll(context, newData)
            }
            ACTION_SNOOZE -> {
                val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                nm.cancel(taskId.toInt())
                val updated = data.tasks.map { t ->
                    if (t.id == taskId) t.copy(nextDate = ReglamentDate.addDays(ReglamentDate.today(), 1)) else t
                }
                val newData = data.copy(tasks = updated)
                ReglamentStorage.save(context, newData)
                ReglamentNotifier.refreshAll(context, newData)
            }
            else -> {
                ReglamentNotifier.refreshAll(context, data)
            }
        }
    }

    companion object {
        const val ACTION_CHECK = "ru.pavel.reglament.ACTION_CHECK"
        const val ACTION_DONE = "ru.pavel.reglament.ACTION_DONE"
        const val ACTION_SNOOZE = "ru.pavel.reglament.ACTION_SNOOZE"
        const val EXTRA_TASK_ID = "task_id"
    }
}

object ReglamentNotifier {
    private const val CHANNEL_ID = "reglament_sticky_channel"

    fun refreshAll(context: Context, data: ReglamentData) {
        ensureChannel(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val dueTasks = data.tasks.filter { ReglamentDate.daysFromToday(it.nextDate) <= 0L }
        val activeIds = dueTasks.map { it.id.toInt() }.toSet()

        // Закрываем все старые уведомления задач (включая удалённые и разовые)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            nm.activeNotifications.forEach { sbn ->
                if (sbn.id != 9999 && sbn.id !in activeIds) {
                    nm.cancel(sbn.id)
                }
            }
        }
        data.tasks.filter { it.id.toInt() !in activeIds }.forEach {
            nm.cancel(it.id.toInt())
        }

        dueTasks.forEach { task ->
            val openAppIntent = PendingIntent.getActivity(
                context,
                task.id.toInt(),
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val doneIntent = PendingIntent.getBroadcast(
                context,
                (task.id + 10000).toInt(),
                Intent(context, ReglamentReceiver::class.java).apply {
                    action = ReglamentReceiver.ACTION_DONE
                    putExtra(ReglamentReceiver.EXTRA_TASK_ID, task.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val snoozeIntent = PendingIntent.getBroadcast(
                context,
                (task.id + 20000).toInt(),
                Intent(context, ReglamentReceiver::class.java).apply {
                    action = ReglamentReceiver.ACTION_SNOOZE
                    putExtra(ReglamentReceiver.EXTRA_TASK_ID, task.id)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val days = ReglamentDate.daysFromToday(task.nextDate)
            val statusText = if (days < 0) "Просрочено на ${-days} дн. (срок ${task.nextDate})" else "Срок сегодня (${task.nextDate})"

            val notif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle(task.title)
                .setContentText(statusText)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(openAppIntent)
                .addAction(0, "Сделано", doneIntent)
                .addAction(0, "На завтра", snoozeIntent)
                .build()

            nm.notify(task.id.toInt(), notif)
        }

        val dueVehicle = data.vehicleItems.filter { (it.targetKm - data.currentMileage) <= 500 }
        if (dueVehicle.isNotEmpty()) {
            val v = dueVehicle.first()
            val left = v.targetKm - data.currentMileage
            val text = if (left <= 0) "Пора менять! Пробег ${data.currentMileage} из ${v.targetKm} км"
            else "Осталось $left км (цель ${v.targetKm})"

            val openIntent = PendingIntent.getActivity(
                context, 9999, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val vNotif = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_today)
                .setContentTitle("Мимимишка: ${v.title}")
                .setContentText(text)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setOngoing(true)
                .setContentIntent(openIntent)
                .build()
            nm.notify(9999, vNotif)
        } else {
            nm.cancel(9999)
        }

        scheduleNextAlarm(context, data)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Напоминания Регламента",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Постоянные уведомления о делах по дому и ТО"
                    enableVibration(true)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun scheduleNextAlarm(context: Context, data: ReglamentData) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            7777,
            Intent(context, ReglamentReceiver::class.java).apply { action = ReglamentReceiver.ACTION_CHECK },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, data.notifyHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            }
        } catch (_: Exception) {
            am.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }
}
