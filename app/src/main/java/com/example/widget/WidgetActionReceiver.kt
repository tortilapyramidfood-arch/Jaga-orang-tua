package com.example.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.data.local.JagaOrangTuaDatabase
import com.example.data.local.LocalFamilyUpdateEntity
import com.example.data.local.OutboxEventEntity
import com.example.platform.FamilySyncWorker
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Private (android:exported="false") BroadcastReceiver for 1-tap widget actions.
 * Blocks third-party apps from spoofing check-in broadcasts while allowing the system
 * AppWidgetHost to invoke our PendingIntent safely.
 */
class WidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_QUICK_CHECKIN) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                performOneTapWidgetCheckIn(context)
                JagaOrangTuaWidgetProvider.requestWidgetRefresh(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun performOneTapWidgetCheckIn(context: Context) {
        val activeUid = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        } ?: return

        val dao = JagaOrangTuaDatabase.getInstance(context).dao()
        val profile = dao.getProfile(activeUid) ?: return
        val relations = dao.getActiveRelationsOnce(profile.userId)
        val now = System.currentTimeMillis()
        val timeText = SimpleDateFormat("HH:mm", Locale.forLanguageTag("id-ID")).format(Date(now))
        val isChildMode = profile.mode == "child"
        val kind = if (isChildMode) "greeting" else "checkin_ok"
        val msg = if (isChildMode) {
            "Sapaan hangat dari ${profile.nickname} (Widget pukul $timeText): semoga sehat selalu!"
        } else {
            "Saya sehat & baik-baik saja (dikirim 1 sentuhan dari Widget pukul $timeText)."
        }

        if (relations.isEmpty()) {
            val eventId = "wgt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            dao.upsertFamilyUpdate(
                LocalFamilyUpdateEntity(
                    updateId = eventId,
                    ownerUid = profile.userId,
                    relationId = "local_self",
                    senderUid = profile.userId,
                    senderName = profile.nickname,
                    kind = kind,
                    message = msg,
                    dueAtMillis = 0L,
                    createdAtMillis = now,
                    synced = false
                )
            )
            return
        }

        for (rel in relations) {
            val clientEventId = "wgt_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            dao.upsertFamilyUpdate(
                LocalFamilyUpdateEntity(
                    updateId = "upd_$clientEventId",
                    ownerUid = profile.userId,
                    relationId = rel.relationId,
                    senderUid = profile.userId,
                    senderName = profile.nickname,
                    kind = kind,
                    message = msg,
                    dueAtMillis = 0L,
                    createdAtMillis = now,
                    synced = false
                )
            )
            dao.enqueueOutbox(
                OutboxEventEntity(
                    clientEventId = clientEventId,
                    ownerUid = profile.userId,
                    eventType = "FAMILY_UPDATE",
                    relationId = rel.relationId,
                    targetUidsCsv = "${rel.parentUid},${rel.childUid}",
                    kind = kind,
                    message = msg,
                    dueAtMillis = 0L,
                    createdAtMillis = now
                )
            )
        }
        FamilySyncWorker.enqueueImmediateSync(context)
    }

    companion object {
        const val ACTION_QUICK_CHECKIN = "com.example.widget.ACTION_QUICK_CHECKIN"
    }
}
