package com.example.platform

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.JagaOrangTuaDatabase
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Evaluates Parent-consented Guardian check-in windows (07:00 & 20:00) in WIB/WITA/WIT:
 * - After 45 minutes unconfirmed -> alerts Primary Child ("awaiting_primary")
 * - After +15 minutes (60 min total) -> escalates to Backup Child ("escalated_backup")
 * Zero location tracking.
 */
class GuardianCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val uid = try {
            Firebase.auth.currentUser?.uid
        } catch (_: Exception) {
            null
        } ?: return Result.success()

        val dao = JagaOrangTuaDatabase.getInstance(applicationContext).dao()
        val guardians = dao.getGuardiansOnce(uid).filter { it.enabled }
        val nowMillis = System.currentTimeMillis()

        for (g in guardians) {
            val state = evaluateEscalationState(
                timezoneId = g.timezoneId,
                nowMillis = nowMillis,
                lastCheckInMillis = g.lastCheckInMillis,
                currentEscalationState = g.escalationState
            )
            if (state == "awaiting_primary" && g.primaryChildUid == uid) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_GUARDIAN,
                    notificationId = 5001,
                    title = "Perhatian Keluarga: ${g.parentName}",
                    body = "Belum ada konfirmasi kabar setelah 45 menit. Silakan hubungi ${g.parentName} untuk memastikan keadaan.",
                    openTab = "reminders"
                )
            } else if (state == "escalated_backup" && (g.backupChildUid == uid || g.primaryChildUid == uid)) {
                NotificationHelper.postNotification(
                    context = applicationContext,
                    channelId = NotificationHelper.CHANNEL_GUARDIAN,
                    notificationId = 5002,
                    title = "Eskalasi Cadangan Guardian: ${g.parentName}",
                    body = "Belum ditangani setelah 60 menit sejak jadwal kabar. Mohon segera hubungi ${g.parentName}.",
                    openTab = "reminders"
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_GUARDIAN = "jaga_guardian_periodic_check"

        fun schedulePeriodicCheck(context: Context) {
            val request = PeriodicWorkRequestBuilder<GuardianCheckWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_GUARDIAN,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }

        /**
         * Pure deterministic escalation evaluator used by both Worker and Unit Tests.
         */
        fun evaluateEscalationState(
            timezoneId: String,
            nowMillis: Long,
            lastCheckInMillis: Long,
            currentEscalationState: String = "normal"
        ): String {
            if (currentEscalationState == "acknowledged") {
                return "acknowledged"
            }

            val tz = TimeZone.getTimeZone(timezoneId)
            val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)
            val minutesOfDay = hour * 60 + minute

            val morningStart = 7 * 60 // 07:00
            val eveningStart = 20 * 60 // 20:00

            val activeWindowStartCal = Calendar.getInstance(tz).apply {
                timeInMillis = nowMillis
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            val minutesSinceWindowStart = when {
                minutesOfDay in morningStart..(morningStart + 180) -> {
                    activeWindowStartCal.set(Calendar.HOUR_OF_DAY, 7)
                    activeWindowStartCal.set(Calendar.MINUTE, 0)
                    minutesOfDay - morningStart
                }
                minutesOfDay in eveningStart..(eveningStart + 180) -> {
                    activeWindowStartCal.set(Calendar.HOUR_OF_DAY, 20)
                    activeWindowStartCal.set(Calendar.MINUTE, 0)
                    minutesOfDay - eveningStart
                }
                else -> return "normal"
            }

            // Already confirmed after this window opened
            if (lastCheckInMillis >= activeWindowStartCal.timeInMillis) {
                return "normal"
            }

            return when {
                minutesSinceWindowStart >= 60 -> "escalated_backup"
                minutesSinceWindowStart >= 45 -> "awaiting_primary"
                else -> "normal"
            }
        }
    }
}
