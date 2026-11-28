package com.example.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.JagaOrangTuaDatabase
import com.example.widget.JagaOrangTuaWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores AlarmManager reminder schedules, WorkManager sync jobs, and Widget state
 * automatically after device restart or app update.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.createChannels(context)
                val dao = JagaOrangTuaDatabase.getInstance(context).dao()
                val profile = dao.getMostRecentProfile()
                if (profile != null) {
                    val reminder = dao.getReminderConfigOnce(profile.userId)
                    if (reminder != null) {
                        ReminderAlarmScheduler.syncAlarms(context, reminder)
                    }
                }
                FamilySyncWorker.enqueueImmediateSync(context)
                GuardianCheckWorker.schedulePeriodicCheck(context)
                JagaOrangTuaWidgetProvider.requestWidgetRefresh(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
