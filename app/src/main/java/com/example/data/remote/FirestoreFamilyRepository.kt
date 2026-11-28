package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.OutboxEventEntity
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.UUID

class FirestoreFamilyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Pengguna wajib masuk dengan Google sebelum mengakses Firestore.")
        }
        return uid
    }

    fun generateAccountCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val random = SecureRandom()
        fun block(len: Int) = (1..len).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
        return "JOT-${block(4)}-${block(4)}"
    }

    private fun <T> Flow<T>.logFirestoreErrors(op: OperationType, path: String, expectedUid: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val exceptionToLog = firestoreError ?: (error as? Exception)
            if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
                handleFirestoreError(exceptionToLog, op, path)
            }
            throw error
        }

    // --- 1. Profile & Account Code ---
    fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logFirestoreErrors(OperationType.GET, path, userId)
        )
    }

    suspend fun ensureAndSaveProfile(
        nickname: String,
        mode: String,
        emergencyPhone: String,
        existingAccountCode: String? = null
    ): Result<UserProfileDoc> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val cleanName = nickname.trim().take(80)
            require(cleanName.isNotEmpty()) { "Nama panggilan tidak boleh kosong." }
            require(mode in setOf("parent", "child", "both")) { "Mode tampilan tidak valid." }
            val cleanPhone = emergencyPhone.trim().take(21)

            val docRef = db.collection("users").document(uid)
            path = docRef.path
            val existingSnap = docRef.get().await()

            val accountCode = if (existingSnap.exists()) {
                val currentCode = existingSnap.getString("accountCode")?.takeIf { it.isNotBlank() }
                    ?: existingAccountCode?.takeIf { it.isNotBlank() }
                    ?: generateAccountCode()
                val updateMap = mapOf(
                    "nickname" to cleanName,
                    "mode" to mode,
                    "emergencyPhone" to cleanPhone,
                    "lastSyncAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
                upsertAccountCodeDirectory(uid, currentCode, cleanName, mode)
                currentCode
            } else {
                val newCode = existingAccountCode?.takeIf { it.matches(Regex("^[A-Z0-9\\-]{6,43}$")) }
                    ?: generateAccountCode()
                val createMap = mapOf(
                    "userId" to uid,
                    "nickname" to cleanName,
                    "mode" to mode,
                    "accountCode" to newCode,
                    "emergencyPhone" to cleanPhone,
                    "lastSyncAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
                upsertAccountCodeDirectory(uid, newCode, cleanName, mode)
                newCode
            }

            Result.success(
                UserProfileDoc(
                    id = uid,
                    userId = uid,
                    nickname = cleanName,
                    mode = mode,
                    accountCode = accountCode,
                    emergencyPhone = cleanPhone
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun upsertAccountCodeDirectory(
        uid: String,
        code: String,
        nickname: String,
        mode: String
    ) {
        val codeRef = db.collection("account_codes").document(code)
        val snap = codeRef.get().await()
        if (snap.exists() && snap.getString("ownerUid") == uid) {
            codeRef.update(
                mapOf(
                    "nickname" to nickname,
                    "mode" to mode,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else if (!snap.exists()) {
            codeRef.set(
                mapOf(
                    "ownerUid" to uid,
                    "nickname" to nickname,
                    "mode" to mode,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    // --- 2. Invites & Relations (QR + App Links) ---
    fun observeInvites(userId: String): Flow<List<FamilyInviteDoc>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "invites"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(FamilyInviteDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, userId)
        )
    }

    fun observeRelations(userId: String): Flow<List<FamilyRelationDoc>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "relations"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(FamilyRelationDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .filter { it.status == "active" }
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, userId)
        )
    }

    suspend fun createInviteByAccountCode(
        inviterName: String,
        inviterRole: String,
        recipientCodeRaw: String
    ): Result<FamilyInviteDoc> {
        var path = "account_codes"
        return try {
            val uid = requireUserId()
            require(inviterRole in setOf("parent", "child")) { "Peran undangan tidak valid." }
            val normalizedCode = recipientCodeRaw.trim().uppercase()
            require(normalizedCode.matches(Regex("^[A-Z0-9\\-]{6,43}$"))) {
                "Format kode akun penerima tidak valid (contoh: JOT-XXXX-XXXX)."
            }

            path = "account_codes/$normalizedCode"
            val lookupSnap = db.collection("account_codes").document(normalizedCode).get().await()
            if (!lookupSnap.exists()) {
                return Result.failure(IllegalArgumentException("Kode akun $normalizedCode belum terdaftar. Pastikan keluarga sudah menyimpan profil."))
            }
            val recipientUid = lookupSnap.getString("ownerUid") ?: ""
            val recipientName = lookupSnap.getString("nickname") ?: "Keluarga"
            if (recipientUid.isBlank() || recipientUid == uid) {
                return Result.failure(IllegalArgumentException("Tidak dapat mengundang akun Anda sendiri."))
            }

            val inviteId = "inv_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            path = "invites/$inviteId"
            val payload = mapOf(
                "inviterUid" to uid,
                "inviterName" to inviterName.trim().take(80).ifEmpty { "Keluarga" },
                "inviterRole" to inviterRole,
                "recipientUid" to recipientUid,
                "recipientCode" to normalizedCode,
                "recipientName" to recipientName.take(80),
                "participantUids" to listOf(uid, recipientUid),
                "status" to "pending",
                "expiresAtMillis" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("invites").document(inviteId).set(payload).await()
            Result.success(
                FamilyInviteDoc(
                    id = inviteId,
                    inviterUid = uid,
                    inviterName = inviterName,
                    inviterRole = inviterRole,
                    recipientUid = recipientUid,
                    recipientCode = normalizedCode,
                    recipientName = recipientName,
                    participantUids = listOf(uid, recipientUid),
                    status = "pending",
                    expiresAtMillis = expiresAt
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun respondToInvite(
        invite: FamilyInviteDoc,
        accept: Boolean,
        currentUserNickname: String
    ): Result<Unit> {
        val invitePath = "invites/${invite.id}"
        return try {
            val uid = requireUserId()
            require(invite.id.isNotBlank()) { "ID undangan tidak valid." }
            require(invite.recipientUid == uid) { "Hanya penerima undangan yang dapat menyetujui atau menolak." }
            if (accept && System.currentTimeMillis() > invite.expiresAtMillis) {
                return Result.failure(IllegalStateException("Undangan sudah kedaluwarsa (>24 jam). Minta undangan baru."))
            }

            val newStatus = if (accept) "accepted" else "declined"
            db.collection("invites").document(invite.id).update(
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            if (accept) {
                val parentUid = if (invite.inviterRole == "parent") invite.inviterUid else uid
                val parentName = if (invite.inviterRole == "parent") invite.inviterName else currentUserNickname.ifBlank { "Orang Tua" }
                val childUid = if (invite.inviterRole == "child") invite.inviterUid else uid
                val childName = if (invite.inviterRole == "child") invite.inviterName else currentUserNickname.ifBlank { "Anak" }

                val relationId = "rel_${parentUid.take(12)}_${childUid.take(12)}"
                val relPayload = mapOf(
                    "parentUid" to parentUid,
                    "parentName" to parentName.take(80),
                    "childUid" to childUid,
                    "childName" to childName.take(80),
                    "participantUids" to listOf(parentUid, childUid),
                    "status" to "active",
                    "createdFromInviteId" to invite.id,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("relations").document(relationId).set(relPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, invitePath)
            Result.failure(e)
        }
    }

    suspend fun cancelInvite(inviteId: String): Result<Unit> {
        val path = "invites/$inviteId"
        return try {
            requireUserId()
            require(inviteId.isNotBlank())
            db.collection("invites").document(inviteId).update(
                mapOf(
                    "status" to "cancelled",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun severRelation(relationId: String): Result<Unit> {
        val path = "relations/$relationId"
        return try {
            requireUserId()
            require(relationId.isNotBlank())
            db.collection("relations").document(relationId).update(
                mapOf(
                    "status" to "severed",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 3. Family Updates & Outbox Sync ---
    fun observeFamilyUpdates(userId: String): Flow<List<FamilyUpdateDoc>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "family_updates"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(FamilyUpdateDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, userId)
        )
    }

    suspend fun pushOutboxEvent(event: OutboxEventEntity, senderName: String): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (event.ownerUid != uid) {
            return Result.failure(IllegalStateException("Antrean milik akun lain; dilewati demi keamanan."))
        }

        val participants = event.targetUidsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return when (event.eventType) {
            "FAMILY_UPDATE" -> {
                val docId = "upd_${event.clientEventId}"
                val path = "family_updates/$docId"
                try {
                    val payload = mapOf(
                        "relationId" to event.relationId,
                        "senderUid" to uid,
                        "senderName" to senderName.take(80).ifBlank { "Keluarga" },
                        "participantUids" to if (participants.size == 2) participants else listOf(uid),
                        "kind" to event.kind,
                        "message" to event.message.take(240).ifBlank { "Kabar baik" },
                        "dueAtMillis" to event.dueAtMillis.coerceAtLeast(0L),
                        "clientEventId" to event.clientEventId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    db.collection("family_updates").document(docId).set(payload).await()
                    Result.success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.CREATE, path)
                    Result.failure(e)
                }
            }
            "SOS_EVENT" -> {
                val docId = "sos_${event.clientEventId}"
                val path = "sos_events/$docId"
                try {
                    val primaryChild = participants.firstOrNull { it != uid } ?: ""
                    val backupChild = participants.filter { it != uid }.getOrNull(1) ?: ""
                    val payload = mapOf(
                        "parentUid" to uid,
                        "parentName" to senderName.take(80).ifBlank { "Orang Tua" },
                        "primaryChildUid" to primaryChild,
                        "backupChildUid" to backupChild,
                        "participantUids" to participants.take(3),
                        "status" to "active",
                        "note" to event.message.take(200),
                        "handledByUid" to "",
                        "handledByName" to "",
                        "clientEventId" to event.clientEventId,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    db.collection("sos_events").document(docId).set(payload).await()
                    Result.success(Unit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    handleFirestoreError(e, OperationType.CREATE, path)
                    Result.failure(e)
                }
            }
            else -> Result.success(Unit)
        }
    }

    // --- 4. Reminders Config ---
    fun observeReminderConfig(userId: String): Flow<ReminderConfigDoc?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId/reminders/default"
        emitAll(
            db.collection("users").document(userId).collection("reminders").document("default")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(ReminderConfigDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logFirestoreErrors(OperationType.GET, path, userId)
        )
    }

    suspend fun saveReminderConfig(config: ReminderConfigDoc): Result<Unit> {
        var path = "users/unauthenticated/reminders/default"
        return try {
            val uid = requireUserId()
            val medTime = config.medicationTime.trim()
            require(medTime.isEmpty() || medTime.matches(Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$"))) {
                "Format waktu obat harus HH:mm (contoh 08:30)."
            }
            val ref = db.collection("users").document(uid).collection("reminders").document("default")
            path = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "morningEveningEnabled" to config.morningEveningEnabled,
                        "mealReminderEnabled" to config.mealReminderEnabled,
                        "medicationTime" to medTime,
                        "lastMorningConfirmDate" to config.lastMorningConfirmDate.take(16),
                        "lastMealConfirmDate" to config.lastMealConfirmDate.take(16),
                        "lastMedConfirmDate" to config.lastMedConfirmDate.take(16),
                        "lastEveningConfirmDate" to config.lastEveningConfirmDate.take(16),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "morningEveningEnabled" to config.morningEveningEnabled,
                        "mealReminderEnabled" to config.mealReminderEnabled,
                        "medicationTime" to medTime,
                        "lastMorningConfirmDate" to config.lastMorningConfirmDate.take(16),
                        "lastMealConfirmDate" to config.lastMealConfirmDate.take(16),
                        "lastMedConfirmDate" to config.lastMedConfirmDate.take(16),
                        "lastEveningConfirmDate" to config.lastEveningConfirmDate.take(16),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- 5. Guardian (Perhatian Keluarga) ---
    fun observeGuardianConfigs(userId: String): Flow<List<GuardianConfigDoc>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "guardian_configs"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(GuardianConfigDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .logFirestoreErrors(OperationType.LIST, path, userId)
        )
    }

    suspend fun saveGuardianConfig(
        parentName: String,
        primaryChildUid: String,
        primaryChildName: String,
        backupChildUid: String,
        backupChildName: String,
        timezoneId: String,
        enabled: Boolean,
        escalationState: String = "normal",
        lastCheckInMillis: Long = System.currentTimeMillis()
    ): Result<Unit> {
        var path = "guardian_configs/unauthenticated"
        return try {
            val uid = requireUserId()
            require(primaryChildUid.isNotBlank()) { "Pilih Anak Utama terlebih dahulu." }
            require(timezoneId in setOf("Asia/Jakarta", "Asia/Makassar", "Asia/Jayapura")) {
                "Zona waktu tidak valid."
            }
            val participants = buildList {
                add(uid)
                add(primaryChildUid)
                if (backupChildUid.isNotBlank() && backupChildUid != primaryChildUid) {
                    add(backupChildUid)
                }
            }.distinct()

            val ref = db.collection("guardian_configs").document(uid)
            path = ref.path
            val existing = ref.get().await()
            val nowMillis = System.currentTimeMillis()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "parentName" to parentName.take(80).ifBlank { "Orang Tua" },
                        "primaryChildUid" to primaryChildUid,
                        "primaryChildName" to primaryChildName.take(80).ifBlank { "Anak Utama" },
                        "backupChildUid" to backupChildUid,
                        "backupChildName" to backupChildName.take(80),
                        "participantUids" to participants,
                        "timezoneId" to timezoneId,
                        "enabled" to enabled,
                        "primaryEscalationMinutes" to 45L,
                        "backupEscalationMinutes" to 15L,
                        "escalationState" to escalationState,
                        "lastCheckInMillis" to lastCheckInMillis,
                        "lastSyncMillis" to nowMillis,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "parentUid" to uid,
                        "parentName" to parentName.take(80).ifBlank { "Orang Tua" },
                        "primaryChildUid" to primaryChildUid,
                        "primaryChildName" to primaryChildName.take(80).ifBlank { "Anak Utama" },
                        "backupChildUid" to backupChildUid,
                        "backupChildName" to backupChildName.take(80),
                        "participantUids" to participants,
                        "timezoneId" to timezoneId,
                        "enabled" to enabled,
                        "primaryEscalationMinutes" to 45L,
                        "backupEscalationMinutes" to 15L,
                        "escalationState" to escalationState,
                        "lastCheckInMillis" to lastCheckInMillis,
                        "lastSyncMillis" to nowMillis,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun acknowledgeGuardianAlert(parentUid: String): Result<Unit> {
        val path = "guardian_configs/$parentUid"
        return try {
            requireUserId()
            db.collection("guardian_configs").document(parentUid).update(
                mapOf(
                    "escalationState" to "acknowledged",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 6. SOS Events ---
    fun observeSosEvents(userId: String): Flow<List<SosEventDoc>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "sos_events"
        emitAll(
            db.collection(path)
                .whereArrayContains("participantUids", userId)
                .snapshots()
                .map { qs ->
                    qs.toObjects(SosEventDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .logFirestoreErrors(OperationType.LIST, path, userId)
        )
    }

    suspend fun updateSosStatus(
        eventId: String,
        newStatus: String,
        handlerName: String
    ): Result<Unit> {
        val path = "sos_events/$eventId"
        return try {
            val uid = requireUserId()
            require(newStatus in setOf("acknowledged", "resolved"))
            db.collection("sos_events").document(eventId).update(
                mapOf(
                    "status" to newStatus,
                    "handledByUid" to uid,
                    "handledByName" to handlerName.take(80).ifBlank { "Keluarga" },
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- 6b. FCM Device Push Tokens (Owner-Scoped) ---
    suspend fun saveFcmDeviceToken(
        deviceId: String,
        fcmToken: String,
        appVersion: String
    ): Result<Unit> {
        var path = "users/unauthenticated/devices"
        return try {
            val uid = requireUserId()
            val cleanDeviceId = deviceId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)
            require(cleanDeviceId.isNotEmpty()) { "ID perangkat tidak valid." }
            require(fcmToken.length in 10..512) { "Token notifikasi tidak valid." }
            val ref = db.collection("users").document(uid).collection("devices").document(cleanDeviceId)
            path = ref.path
            ref.set(
                mapOf(
                    "fcmToken" to fcmToken,
                    "platform" to "android",
                    "appVersion" to appVersion.take(32),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteFcmDeviceToken(deviceId: String): Result<Unit> {
        var path = "users/unauthenticated/devices"
        return try {
            val uid = requireUserId()
            val cleanDeviceId = deviceId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(64)
            if (cleanDeviceId.isEmpty()) return Result.success(Unit)
            val ref = db.collection("users").document(uid).collection("devices").document(cleanDeviceId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- 7. Complete Account & Server Data Erasure ---
    suspend fun eraseServerAccountData(accountCode: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()

            // 1. Delete relations
            val rels = db.collection("relations").whereArrayContains("participantUids", uid).get().await()
            for (doc in rels.documents) doc.reference.delete().await()

            // 2. Delete invites
            val invites = db.collection("invites").whereArrayContains("participantUids", uid).get().await()
            for (doc in invites.documents) doc.reference.delete().await()

            // 3. Delete family updates
            val updates = db.collection("family_updates").whereArrayContains("participantUids", uid).get().await()
            for (doc in updates.documents) doc.reference.delete().await()

            // 4. Delete SOS events
            val sos = db.collection("sos_events").whereArrayContains("participantUids", uid).get().await()
            for (doc in sos.documents) doc.reference.delete().await()

            // 5. Delete own Guardian config
            path = "guardian_configs/$uid"
            db.collection("guardian_configs").document(uid).delete().await()

            // 6. Delete reminders subcollection
            path = "users/$uid/reminders/default"
            db.collection("users").document(uid).collection("reminders").document("default").delete().await()

            // 6b. Delete FCM device tokens subcollection
            path = "users/$uid/devices"
            val devices = db.collection("users").document(uid).collection("devices").get().await()
            for (doc in devices.documents) doc.reference.delete().await()

            // 7. Delete account code directory entry
            if (accountCode.isNotBlank()) {
                path = "account_codes/$accountCode"
                db.collection("account_codes").document(accountCode).delete().await()
            }

            // 8. Delete profile document
            path = "users/$uid"
            db.collection("users").document(uid).delete().await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
