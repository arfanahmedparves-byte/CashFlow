package com.example.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.DragonDatabase
import com.example.data.local.MarketScheduleEntity
import com.example.data.local.MarketWeekdays
import com.example.data.local.PreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object MarketReminderScheduler {
    private const val ALARM_REQUEST_CODE = 4091
    const val NOTIFICATION_ID_MARKET = 2002

    fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun buildDailySummaryText(
        schedules: List<MarketScheduleEntity>,
        todayCode: String = MarketWeekdays.todayCode(),
        tomorrowCode: String = MarketWeekdays.tomorrowCode()
    ): Pair<String, String>? {
        if (schedules.isEmpty()) return null
        val todayHaat = schedules.filter { todayCode in MarketWeekdays.parseCodes(it.haatDays) }
        val todayOff = schedules.filter { todayCode in MarketWeekdays.parseCodes(it.offDays) }
        val tomorrowHaat = schedules.filter { tomorrowCode in MarketWeekdays.parseCodes(it.haatDays) }
        val tomorrowOff = schedules.filter { tomorrowCode in MarketWeekdays.parseCodes(it.offDays) }

        val parts = mutableListOf<String>()
        if (todayHaat.isNotEmpty()) {
            parts.add("আজ হাট: ${todayHaat.joinToString(", ") { it.areaName }}")
        }
        if (todayOff.isNotEmpty()) {
            parts.add("আজ বন্ধ: ${todayOff.joinToString(", ") { it.areaName }}")
        }
        if (tomorrowHaat.isNotEmpty()) {
            parts.add("আগামীকাল হাট: ${tomorrowHaat.joinToString(", ") { it.areaName }}")
        }
        if (tomorrowOff.isNotEmpty()) {
            parts.add("আগামীকাল বন্ধ: ${tomorrowOff.joinToString(", ") { it.areaName }}")
        }
        if (parts.isEmpty()) return null
        val title = "হাট ও বাজার রিমাইন্ডার (${MarketWeekdays.fullLabel(todayCode)})"
        return title to parts.joinToString(" • ")
    }

    /**
     * Policy-compliant daily inexact alarm (no SCHEDULE_EXACT_ALARM permission needed).
     */
    fun scheduleDailyAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, MarketReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pi
        )
    }

    fun cancelDailyAlarm(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, MarketReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pi)
    }

    suspend fun maybePostDailyReminder(context: Context, force: Boolean = false): Boolean {
        if (!ReminderNotificationHelper.hasNotificationPermission(context)) return false
        val prefs = PreferencesManager(context)
        val settings = prefs.getCurrentSettings()
        if (!force && !settings.reminderNotificationsEnabled) return false

        val todayKey = todayDateKey()
        if (!force && prefs.getLastMarketReminderDate() == todayKey) return false

        val db = DragonDatabase.getInstance(context)
        val schedules = db.smartFeaturesDao().getAllMarketSchedulesOnce()
        val summary = buildDailySummaryText(schedules) ?: return false

        val posted = ReminderNotificationHelper.postReminder(
            context = context,
            notificationId = NOTIFICATION_ID_MARKET,
            title = summary.first,
            body = summary.second
        )
        if (posted) {
            prefs.setLastMarketReminderDate(todayKey)
        }
        return posted
    }
}

class MarketReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MarketReminderScheduler.maybePostDailyReminder(context.applicationContext, force = false)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
