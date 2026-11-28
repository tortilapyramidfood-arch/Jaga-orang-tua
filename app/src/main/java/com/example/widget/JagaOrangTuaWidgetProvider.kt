package com.example.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.data.local.JagaOrangTuaDatabase
import com.example.security.PhoneSanitizer
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Native Smart Widget (Widget First) connected directly to real user identity and Room Database.
 * Supports 1-tap offline-first check-in (Parent mode) and greeting + direct dial (Child mode).
 * Action clicks route through private non-exported WidgetActionReceiver to block external spoofing.
 */
class JagaOrangTuaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                for (widgetId in appWidgetIds) {
                    updateSingleWidget(context, appWidgetManager, widgetId)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun updateSingleWidget(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int
    ) {
        val dao = JagaOrangTuaDatabase.getInstance(context).dao()
        val activeUid = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        }
        val profile = if (activeUid != null) dao.getProfile(activeUid) else null
        val views = RemoteViews(context.packageName, R.layout.widget_jaga_orang_tua)

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "home")
        }
        val openAppPi = PendingIntent.getActivity(
            context,
            1001,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_root, openAppPi)

        val openSosIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_TAB, "sos")
        }
        val openSosPi = PendingIntent.getActivity(
            context,
            1002,
            openSosIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_btn_sos, openSosPi)

        if (profile == null) {
            views.setTextViewText(R.id.widget_identity, context.getString(R.string.widget_status_unauthenticated))
            views.setTextViewText(R.id.widget_status_line, "Buka aplikasi dan masuk dengan Google terlebih dahulu.")
            views.setTextViewText(R.id.widget_sync_badge, "Belum masuk")
            views.setTextViewText(R.id.widget_btn_checkin, context.getString(R.string.widget_btn_checkin))
            views.setTextViewText(R.id.widget_btn_sos, context.getString(R.string.widget_btn_sos))
            views.setOnClickPendingIntent(R.id.widget_btn_checkin, openAppPi)
        } else {
            val isChildMode = profile.mode == "child"
            val modeLabel = when (profile.mode) {
                "parent" -> "Orang Tua"
                "child" -> "Anak"
                else -> "Keduanya"
            }
            val latest = dao.getLatestFamilyUpdate(profile.userId)
            val pendingCount = dao.countPendingOutbox(profile.userId)
            val timeFmt = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID"))

            views.setTextViewText(R.id.widget_identity, "${profile.nickname} • $modeLabel")
            val statusLine = if (latest != null) {
                "${latest.senderName} (${timeFmt.format(Date(latest.createdAtMillis))}): ${latest.message}"
            } else {
                if (isChildMode) {
                    "Belum ada kabar hari ini. Kirim sapaan hangat ke orang tua."
                } else {
                    "Belum ada kabar hari ini. Sentuh tombol hijau untuk mengabari keluarga."
                }
            }
            views.setTextViewText(R.id.widget_status_line, statusLine)
            views.setTextViewText(
                R.id.widget_sync_badge,
                if (pendingCount > 0) "Antrean: $pendingCount" else "Tersinkron"
            )

            views.setTextViewText(
                R.id.widget_btn_checkin,
                if (isChildMode) "♡ SAPA ORANG TUA" else context.getString(R.string.widget_btn_checkin)
            )

            val cleanPhone = PhoneSanitizer.sanitizeDialNumber(profile.emergencyPhone)
            if (isChildMode && cleanPhone != null) {
                views.setTextViewText(R.id.widget_btn_sos, "Telepon")
                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanPhone")).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val dialPi = PendingIntent.getActivity(
                    context,
                    1004,
                    dialIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_btn_sos, dialPi)
            } else {
                views.setTextViewText(R.id.widget_btn_sos, context.getString(R.string.widget_btn_sos))
                views.setOnClickPendingIntent(R.id.widget_btn_sos, openSosPi)
            }

            // Route 1-tap action strictly to non-exported WidgetActionReceiver
            val checkInIntent = Intent(context, WidgetActionReceiver::class.java).apply {
                action = WidgetActionReceiver.ACTION_QUICK_CHECKIN
            }
            val checkInPi = PendingIntent.getBroadcast(
                context,
                1003,
                checkInIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_btn_checkin, checkInPi)
        }

        manager.updateAppWidget(widgetId, views)
    }

    companion object {
        fun requestWidgetRefresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, JagaOrangTuaWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(context, JagaOrangTuaWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }
}
