package com.example.platform

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.JagaOrangTuaDatabase
import com.example.data.remote.FirestoreFamilyRepository
import com.example.widget.JagaOrangTuaWidgetProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.concurrent.TimeUnit

/**
 * Offline-First WorkManager sync worker that drains Room outbox_events to Cloud Firestore
 * whenever network connectivity becomes available.
 */
class FamilySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: Exception) {
            null
        } ?: return Result.success()

        val dao = JagaOrangTuaDatabase.getInstance(applicationContext).dao()
        val pending = dao.getOutboxOnce(currentUser.uid)
        if (pending.isEmpty()) {
            return Result.success()
        }

        val profile = dao.getProfile(currentUser.uid)
        val senderName = profile?.nickname ?: currentUser.displayName ?: "Keluarga"
        val repo = FirestoreFamilyRepository(applicationContext)

        var anyRetryNeeded = false
        for (event in pending) {
            val pushResult = repo.pushOutboxEvent(event, senderName)
            if (pushResult.isSuccess) {
                dao.removeOutboxEvent(event.clientEventId)
                when (event.eventType) {
                    "FAMILY_UPDATE" -> dao.markFamilyUpdateSynced("upd_${event.clientEventId}")
                    "SOS_EVENT" -> dao.markSosEventSynced("sos_${event.clientEventId}")
                }
            } else {
                val errMsg = pushResult.exceptionOrNull()?.localizedMessage ?: "Gagal sinkron"
                dao.markOutboxRetry(event.clientEventId, errMsg.take(160))
                if (event.retryCount < 5) {
                    anyRetryNeeded = true
                }
            }
        }

        JagaOrangTuaWidgetProvider.requestWidgetRefresh(applicationContext)
        return if (anyRetryNeeded) Result.retry() else Result.success()
    }

    companion object {
        private const val UNIQUE_IMMEDIATE = "jaga_outbox_sync_now"
        private const val UNIQUE_PERIODIC = "jaga_outbox_sync_periodic"

        fun enqueueImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<FamilySyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_IMMEDIATE,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun schedulePeriodicSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<FamilySyncWorker>(30, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
