package com.example

import android.app.Application
import com.example.platform.FamilySyncWorker
import com.example.platform.GuardianCheckWorker
import com.example.platform.NotificationHelper

class JagaOrangTuaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.createChannels(this)
        try {
            FamilySyncWorker.schedulePeriodicSync(this)
            GuardianCheckWorker.schedulePeriodicCheck(this)
        } catch (_: Exception) {
            // Safely handle test environments where WorkManager is initialized manually
        }
    }
}
