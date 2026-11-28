package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface JagaOrangTuaDao {
    // --- Profile ---
    @Query("SELECT * FROM local_profile WHERE userId = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profile WHERE userId = :userId LIMIT 1")
    suspend fun getProfile(userId: String): LocalProfileEntity?

    @Query("SELECT * FROM local_profile ORDER BY lastSignInMillis DESC LIMIT 1")
    suspend fun getMostRecentProfile(): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)

    @Query("DELETE FROM local_profile WHERE userId = :userId")
    suspend fun deleteProfile(userId: String)

    // --- Relations ---
    @Query("SELECT * FROM local_relations WHERE ownerUid = :userId AND status = 'active' ORDER BY updatedAtMillis DESC")
    fun observeActiveRelations(userId: String): Flow<List<LocalRelationEntity>>

    @Query("SELECT * FROM local_relations WHERE ownerUid = :userId AND status = 'active'")
    suspend fun getActiveRelationsOnce(userId: String): List<LocalRelationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRelations(relations: List<LocalRelationEntity>)

    @Query("DELETE FROM local_relations WHERE ownerUid = :userId")
    suspend fun clearRelations(userId: String)

    // --- Family Updates ---
    @Query("SELECT * FROM local_family_updates WHERE ownerUid = :userId ORDER BY createdAtMillis DESC LIMIT 60")
    fun observeFamilyUpdates(userId: String): Flow<List<LocalFamilyUpdateEntity>>

    @Query("SELECT * FROM local_family_updates WHERE ownerUid = :userId ORDER BY createdAtMillis DESC LIMIT 1")
    suspend fun getLatestFamilyUpdate(userId: String): LocalFamilyUpdateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFamilyUpdates(updates: List<LocalFamilyUpdateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFamilyUpdate(update: LocalFamilyUpdateEntity)

    @Query("UPDATE local_family_updates SET synced = 1 WHERE updateId = :updateId")
    suspend fun markFamilyUpdateSynced(updateId: String)

    @Query("DELETE FROM local_family_updates WHERE ownerUid = :userId")
    suspend fun clearFamilyUpdates(userId: String)

    // --- Outbox Queue (Offline First) ---
    @Query("SELECT * FROM outbox_events WHERE ownerUid = :userId ORDER BY createdAtMillis ASC")
    fun observeOutbox(userId: String): Flow<List<OutboxEventEntity>>

    @Query("SELECT * FROM outbox_events WHERE ownerUid = :userId ORDER BY createdAtMillis ASC")
    suspend fun getOutboxOnce(userId: String): List<OutboxEventEntity>

    @Query("SELECT * FROM outbox_events ORDER BY createdAtMillis ASC")
    suspend fun getAllPendingOutbox(): List<OutboxEventEntity>

    @Query("SELECT COUNT(*) FROM outbox_events WHERE ownerUid = :userId")
    suspend fun countPendingOutbox(userId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueueOutbox(event: OutboxEventEntity)

    @Query("DELETE FROM outbox_events WHERE clientEventId = :clientEventId")
    suspend fun removeOutboxEvent(clientEventId: String)

    @Query("UPDATE outbox_events SET retryCount = retryCount + 1, lastError = :error WHERE clientEventId = :clientEventId")
    suspend fun markOutboxRetry(clientEventId: String, error: String)

    @Query("DELETE FROM outbox_events WHERE ownerUid = :userId")
    suspend fun clearOutbox(userId: String)

    // --- Reminders ---
    @Query("SELECT * FROM local_reminders WHERE userId = :userId LIMIT 1")
    fun observeReminderConfig(userId: String): Flow<LocalReminderEntity?>

    @Query("SELECT * FROM local_reminders WHERE userId = :userId LIMIT 1")
    suspend fun getReminderConfigOnce(userId: String): LocalReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminderConfig(config: LocalReminderEntity)

    @Query("DELETE FROM local_reminders WHERE userId = :userId")
    suspend fun deleteReminderConfig(userId: String)

    // --- Guardian ---
    @Query("SELECT * FROM local_guardian WHERE ownerUid = :userId ORDER BY lastSyncMillis DESC")
    fun observeGuardians(userId: String): Flow<List<LocalGuardianEntity>>

    @Query("SELECT * FROM local_guardian WHERE ownerUid = :userId")
    suspend fun getGuardiansOnce(userId: String): List<LocalGuardianEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGuardians(items: List<LocalGuardianEntity>)

    @Query("DELETE FROM local_guardian WHERE ownerUid = :userId")
    suspend fun clearGuardians(userId: String)

    // --- SOS Events ---
    @Query("SELECT * FROM local_sos_events WHERE ownerUid = :userId ORDER BY createdAtMillis DESC LIMIT 30")
    fun observeSosEvents(userId: String): Flow<List<LocalSosEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSosEvents(items: List<LocalSosEventEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSosEvent(item: LocalSosEventEntity)

    @Query("UPDATE local_sos_events SET synced = 1 WHERE eventId = :eventId")
    suspend fun markSosEventSynced(eventId: String)

    @Query("DELETE FROM local_sos_events WHERE ownerUid = :userId")
    suspend fun clearSosEvents(userId: String)

    // --- Full Local Purge on Account Switch or Erasure ---
    suspend fun purgeAllUserData(userId: String) {
        deleteProfile(userId)
        clearRelations(userId)
        clearFamilyUpdates(userId)
        clearOutbox(userId)
        deleteReminderConfig(userId)
        clearGuardians(userId)
        clearSosEvents(userId)
    }
}
