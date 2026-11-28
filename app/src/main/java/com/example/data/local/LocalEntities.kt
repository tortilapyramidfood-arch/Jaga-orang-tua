package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_profile")
data class LocalProfileEntity(
    @PrimaryKey val userId: String,
    val nickname: String,
    val mode: String, // parent | child | both
    val accountCode: String,
    val emergencyPhone: String,
    val lastSyncMillis: Long,
    val lastSignInMillis: Long
)

@Entity(tableName = "local_relations")
data class LocalRelationEntity(
    @PrimaryKey val relationId: String,
    val ownerUid: String,
    val parentUid: String,
    val parentName: String,
    val childUid: String,
    val childName: String,
    val status: String, // active | severed
    val updatedAtMillis: Long
)

@Entity(tableName = "local_family_updates")
data class LocalFamilyUpdateEntity(
    @PrimaryKey val updateId: String,
    val ownerUid: String,
    val relationId: String,
    val senderUid: String,
    val senderName: String,
    val kind: String,
    val message: String,
    val dueAtMillis: Long,
    val createdAtMillis: Long,
    val synced: Boolean
)

/**
 * Offline-First durable outbox queue stored in Room SQLite.
 * Drained automatically by WorkManager when connectivity returns,
 * supporting airplane mode, restart recovery, and idempotent clientEventId.
 */
@Entity(tableName = "outbox_events")
data class OutboxEventEntity(
    @PrimaryKey val clientEventId: String,
    val ownerUid: String,
    val eventType: String, // FAMILY_UPDATE | SOS_EVENT | REMINDER_CONFIRM | GUARDIAN_CHECKIN
    val relationId: String,
    val targetUidsCsv: String,
    val kind: String,
    val message: String,
    val dueAtMillis: Long,
    val createdAtMillis: Long,
    val retryCount: Int = 0,
    val lastError: String = ""
)

@Entity(tableName = "local_reminders")
data class LocalReminderEntity(
    @PrimaryKey val userId: String,
    val morningEveningEnabled: Boolean = true,
    val mealReminderEnabled: Boolean = false,
    val medicationTime: String = "",
    val lastMorningConfirmDate: String = "",
    val lastMealConfirmDate: String = "",
    val lastMedConfirmDate: String = "",
    val lastEveningConfirmDate: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "local_guardian")
data class LocalGuardianEntity(
    @PrimaryKey val parentUid: String,
    val ownerUid: String,
    val parentName: String,
    val primaryChildUid: String,
    val primaryChildName: String,
    val backupChildUid: String,
    val backupChildName: String,
    val timezoneId: String,
    val enabled: Boolean,
    val escalationState: String,
    val lastCheckInMillis: Long,
    val lastSyncMillis: Long
)

@Entity(tableName = "local_sos_events")
data class LocalSosEventEntity(
    @PrimaryKey val eventId: String,
    val ownerUid: String,
    val parentUid: String,
    val parentName: String,
    val primaryChildUid: String,
    val backupChildUid: String,
    val status: String, // active | acknowledged | resolved
    val note: String,
    val handledByName: String,
    val createdAtMillis: Long,
    val synced: Boolean
)
