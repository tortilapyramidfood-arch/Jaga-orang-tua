package com.example.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.local.LocalReminderEntity
import java.util.Calendar

/**
 * Play-Policy-compliant Doze-safe AlarmManager scheduler using setAndAllowWhileIdle
 * (does not require restricted SCHEDULE_EXACT_ALARM / USE_EXACT_ALARM permissions).
 */
object ReminderAlarmScheduler {
    const val EXTRA_REMINDER_SLOT = "extra_reminder_slot"
    const val SLOT_MORNING = "morning_0700"
    const val SLOT_MEAL = "meal_1200"
    const val SLOT_MEDICATION = "medication_custom"
    const val SLOT_EVENING = "evening_2000"

    private const val REQ_MORNING = 9001
    private const val REQ_MEAL = 9002
    private const val REQ_MED = 9003
    private const val REQ_EVENING = 9004

    fun syncAlarms(context: Context, config: LocalReminderEntity) {
        if (config.morningEveningEnabled) {
            scheduleDailySlot(context, REQ_MORNING, SLOT_MORNING, 7, 0)
            scheduleDailySlot(context, REQ_EVENING, SLOT_EVENING, 20, 0)
        } else {
            cancelSlot(context, REQ_MORNING, SLOT_MORNING)
            cancelSlot(context, REQ_EVENING, SLOT_EVENING)
        }

        if (config.mealReminderEnabled) {
            scheduleDailySlot(context, REQ_MEAL, SLOT_MEAL, 12, 0)
        } else {
            cancelSlot(context, REQ_MEAL, SLOT_MEAL)
        }

        val medParts = config.medicationTime.split(":")
        if (medParts.size == 2) {
            val h = medParts[0].toIntOrNull()
            val m = medParts[1].toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) {
                scheduleDailySlot(context, REQ_MED, SLOT_MEDICATION, h, m)
            } else {
                cancelSlot(context, REQ_MED, SLOT_MEDICATION)
            }
        } else {
            cancelSlot(context, REQ_MED, SLOT_MEDICATION)
        }
    }

    fun cancelAllAlarms(context: Context) {
        cancelSlot(context, REQ_MORNING, SLOT_MORNING)
        cancelSlot(context, REQ_MEAL, SLOT_MEAL)
        cancelSlot(context, REQ_MED, SLOT_MEDICATION)
        cancelSlot(context, REQ_EVENING, SLOT_EVENING)
    }

    fun scheduleDailySlot(context: Context, requestCode: Int, slot: String, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildPendingIntent(context, requestCode, slot)

        val triggerCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerCal.timeInMillis,
            pendingIntent
        )
    }

    private fun cancelSlot(context: Context, requestCode: Int, slot: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        alarmManager.cancel(buildPendingIntent(context, requestCode, slot))
    }

    private fun buildPendingIntent(context: Context, requestCode: Int, slot: String): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            putExtra(EXTRA_REMINDER_SLOT, slot)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
