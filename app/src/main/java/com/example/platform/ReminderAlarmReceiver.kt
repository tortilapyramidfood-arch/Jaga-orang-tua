package com.example.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.JagaOrangTuaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getStringExtra(ReminderAlarmScheduler.EXTRA_REMINDER_SLOT) ?: return
        val (notifId, title, body) = when (slot) {
            ReminderAlarmScheduler.SLOT_MORNING -> Triple(
                4001,
                "Selamat Pagi — Kabar Keluarga 07.00",
                "Sentuh 'Saya Baik' di aplikasi atau widget agar keluarga tenang hari ini."
            )
            ReminderAlarmScheduler.SLOT_MEAL -> Triple(
                4002,
                "Pengingat Makan Siang 12.00",
                "Jangan lupa makan siang teratur dan minum air putih secukupnya."
            )
            ReminderAlarmScheduler.SLOT_MEDICATION -> Triple(
                4003,
                "Waktunya Minum Obat Sesuai Resep",
                "Konfirmasi obat hari ini di aplikasi Jaga Orang Tua setelah selesai."
            )
            ReminderAlarmScheduler.SLOT_EVENING -> Triple(
                4004,
                "Selamat Malam — Kabar Keluarga 20.00",
                "Kirim kabar malam satu sentuhan sebelum beristirahat."
            )
            else -> return
        }

        NotificationHelper.postNotification(
            context = context,
            channelId = NotificationHelper.CHANNEL_REMINDERS,
            notificationId = notifId,
            title = title,
            body = body,
            openTab = "reminders"
        )

        // Reschedule for tomorrow using persisted Room configuration
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = JagaOrangTuaDatabase.getInstance(context).dao()
                val profile = dao.getMostRecentProfile()
                if (profile != null) {
                    val reminder = dao.getReminderConfigOnce(profile.userId)
                    if (reminder != null) {
                        ReminderAlarmScheduler.syncAlarms(context, reminder)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
