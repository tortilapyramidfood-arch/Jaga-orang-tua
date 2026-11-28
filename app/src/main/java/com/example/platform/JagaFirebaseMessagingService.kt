package com.example.platform

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.example.BuildConfig
import com.example.data.remote.FirestoreFamilyRepository
import com.example.widget.JagaOrangTuaWidgetProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Firebase Cloud Messaging service for real-time cross-device push notifications
 * (SOS emergency requests, Guardian 45m/60m escalations, and family check-in updates)
 * even when the app is completely closed.
 */
class JagaFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        CoroutineScope(Dispatchers.IO).launch {
            syncDeviceTokenIfSignedIn(applicationContext, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        NotificationHelper.createChannels(applicationContext)

        val data = message.data
        val type = data["type"]?.lowercase().orEmpty()
        val title = data["title"]?.take(120)
            ?: message.notification?.title
            ?: when (type) {
                "sos" -> "Bantuan Keluarga (SOS)"
                "guardian" -> "Perhatian Keluarga (Guardian)"
                else -> "Kabar Keluarga Baru"
            }
        val body = data["body"]?.take(240)
            ?: message.notification?.body
            ?: "Buka Jaga Orang Tua untuk melihat kabar terbaru keluarga Anda."

        val (channelId, notifId, targetTab) = when (type) {
            "sos" -> Triple(NotificationHelper.CHANNEL_SOS, 7001, "sos")
            "guardian" -> Triple(NotificationHelper.CHANNEL_GUARDIAN, 7002, "reminders")
            "invite" -> Triple(NotificationHelper.CHANNEL_REMINDERS, 7003, "family")
            else -> Triple(NotificationHelper.CHANNEL_REMINDERS, 7004, "home")
        }

        NotificationHelper.postNotification(
            context = applicationContext,
            channelId = channelId,
            notificationId = notifId,
            title = title,
            body = body,
            openTab = targetTab
        )

        // Refresh widget & trigger local sync so Room state stays up-to-date
        JagaOrangTuaWidgetProvider.requestWidgetRefresh(applicationContext)
        FamilySyncWorker.enqueueImmediateSync(applicationContext)
    }

    companion object {
        private const val TAG = "JagaFcmService"

        fun stableDeviceId(context: Context): String {
            val raw = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            }.getOrNull().orEmpty()
            val sanitized = raw.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
            return if (sanitized.length >= 4) "dev_$sanitized" else "dev_android_primary"
        }

        suspend fun registerCurrentDeviceToken(context: Context): Result<Unit> {
            return try {
                val token = FirebaseMessaging.getInstance().token.await()
                if (token.isNullOrBlank()) {
                    Result.success(Unit)
                } else {
                    syncDeviceTokenIfSignedIn(context, token)
                }
            } catch (e: Exception) {
                Log.w(TAG, "FCM token registration skipped (device offline or Play Services unavailable): ${e.message}")
                Result.failure(e)
            }
        }

        suspend fun syncDeviceTokenIfSignedIn(context: Context, token: String): Result<Unit> {
            val uid = try {
                Firebase.auth.currentUser?.uid
            } catch (_: Exception) {
                null
            } ?: return Result.success(Unit)

            if (uid.isBlank() || token.length < 10) return Result.success(Unit)
            val repo = FirestoreFamilyRepository(context)
            return repo.saveFcmDeviceToken(
                deviceId = stableDeviceId(context),
                fcmToken = token,
                appVersion = BuildConfig.VERSION_NAME
            )
        }

        suspend fun unregisterCurrentDeviceToken(context: Context) {
            try {
                val repo = FirestoreFamilyRepository(context)
                repo.deleteFcmDeviceToken(stableDeviceId(context))
            } catch (e: Exception) {
                Log.w(TAG, "Unable to clear FCM device token on sign-out: ${e.message}")
            }
        }
    }
}
