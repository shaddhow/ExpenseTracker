package com.example.expensetracker

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

/**
 * Manages notification channels, 80% budget alerts, and daily expense reminders.
 */
object NotificationHelper {

    const val CHANNEL_BUDGET_ALERTS = "budget_alerts"
    const val CHANNEL_REMINDERS = "reminders"
    const val NOTIF_ID_BUDGET = 1001
    const val NOTIF_ID_REMINDER = 1002

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return

            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGET_ALERTS,
                "Budget alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts when monthly spending reaches 80% of your budget"
            }

            val reminderChannel = NotificationChannel(
                CHANNEL_REMINDERS,
                "Daily reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Daily evening reminder to log today's expenses"
            }

            manager.createNotificationChannel(budgetChannel)
            manager.createNotificationChannel(reminderChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Checks current month spending against budget; posts a high-priority notification once per month at >= 80%.
     */
    fun checkAndNotifyBudget(context: Context) {
        if (!hasNotificationPermission(context)) return

        val now = Calendar.getInstance()
        val month = now.get(Calendar.MONTH)
        val year = now.get(Calendar.YEAR)
        val monthKey = "$year-$month"
        if (UserManager.getLastBudgetAlertMonth(context) == monthKey) return

        val budget = UserManager.getMonthlyBudget(context)
        if (budget <= 0L) return

        val txCal = Calendar.getInstance()
        val monthExpense = TransactionRepository.getAll(context)
            .filter { !it.isIncome }
            .filter {
                txCal.timeInMillis = it.timeMillis
                txCal.get(Calendar.MONTH) == month && txCal.get(Calendar.YEAR) == year
            }
            .sumOf { it.amount }

        val percent = ((monthExpense * 100) / budget).toInt()
        if (percent < 80) return

        UserManager.setLastBudgetAlertMonth(context, monthKey)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, 3)
        }
        val openPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_BUDGET,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_DISMISS
            putExtra(ReminderReceiver.EXTRA_NOTIF_ID, NOTIF_ID_BUDGET)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_BUDGET,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle("Monthly budget at $percent%")
            .setContentText("${Format.taka(monthExpense)} of ${Format.taka(budget)} used this month.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "VIEW BUDGET", openPending)
            .addAction(0, "DISMISS", dismissPending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_BUDGET, notification)
        } catch (_: SecurityException) {
        }
    }

    fun showDailyReminder(context: Context) {
        if (!hasNotificationPermission(context)) return

        val addIntent = Intent(context, AddExpenseActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val addPending = PendingIntent.getActivity(
            context,
            NOTIF_ID_REMINDER,
            addIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_DISMISS
            putExtra(ReminderReceiver.EXTRA_NOTIF_ID, NOTIF_ID_REMINDER)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_REMINDER,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle("Log today's expenses")
            .setContentText("Takes 10 seconds. Keep your budget on track.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(addPending)
            .addAction(0, "ADD ৳", addPending)
            .addAction(0, "LATER", dismissPending)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIF_ID_REMINDER, notification)
        } catch (_: SecurityException) {
        }
    }

    fun scheduleDailyReminder(context: Context) {
        if (!UserManager.isDailyReminderEnabled(context)) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_DAILY_REMINDER
        }
        val pending = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 20)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            target.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pending
        )
    }

    fun cancelDailyReminder(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ReminderReceiver.ACTION_DAILY_REMINDER
        }
        val pending = PendingIntent.getBroadcast(
            context,
            NOTIF_ID_REMINDER,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pending)
    }

    fun notifyAutoLogged(context: Context, title: String, amount: Long, isIncome: Boolean) {
        if (!hasNotificationPermission(context)) return
        createChannels(context)
        val sign = if (isIncome) "+" else "−"
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            1003,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentTitle("Auto-logged $title")
            .setContentText("$sign ${Format.taka(amount)} · Tap to view")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(context).notify((System.currentTimeMillis() % 10000).toInt() + 2000, notification)
        } catch (_: SecurityException) {
        }
    }
}
