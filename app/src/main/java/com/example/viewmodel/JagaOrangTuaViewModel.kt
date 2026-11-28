package com.example.viewmodel

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AccessibilityPrefsStore
import com.example.data.local.JagaOrangTuaDao
import com.example.data.local.LocalFamilyUpdateEntity
import com.example.data.local.LocalGuardianEntity
import com.example.data.local.LocalProfileEntity
import com.example.data.local.LocalRelationEntity
import com.example.data.local.LocalReminderEntity
import com.example.data.local.LocalSosEventEntity
import com.example.data.local.OutboxEventEntity
import com.example.data.remote.FamilyInviteDoc
import com.example.data.remote.FamilyRelationDoc
import com.example.data.remote.FamilyUpdateDoc
import com.example.data.remote.FirestoreFamilyRepository
import com.example.data.remote.GuardianConfigDoc
import com.example.data.remote.ReminderConfigDoc
import com.example.data.remote.SosEventDoc
import com.example.platform.FamilySyncWorker
import com.example.platform.GuardianCheckWorker
import com.example.platform.JagaFirebaseMessagingService
import com.example.platform.NotificationHelper
import com.example.platform.OemBatteryGuide
import com.example.platform.OemBatteryHelper
import com.example.platform.ReminderAlarmScheduler
import com.example.platform.VoiceFeedbackHelper
import com.example.security.BackupPayloadValidator
import com.example.security.KeystoreCryptoManager
import com.example.widget.JagaOrangTuaWidgetProvider
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ReliabilityReport(
    val checkedAtMillis: Long = 0L,
    val roomOk: Boolean = false,
    val keystoreOk: Boolean = false,
    val channelsOk: Boolean = false,
    val notificationPermissionOk: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val oemGuide: OemBatteryGuide = OemBatteryHelper.currentDeviceGuide(),
    val networkOnline: Boolean = false,
    val widgetInstalledCount: Int = 0,
    val pendingOutboxCount: Int = 0,
    val summaryText: String = "Belum diperiksa."
)

data class WeeklyCareSummary(
    val checkInCount: Int = 0,
    val mealCount: Int = 0,
    val medCount: Int = 0,
    val totalEvents: Int = 0
)

data class MainUiState(
    val userId: String = "",
    val email: String = "",
    val nickname: String = "",
    val mode: String = "parent", // parent | child | both
    val accountCode: String = "",
    val emergencyPhone: String = "",
    val profileSavedOnCloud: Boolean = false,
    val isOnline: Boolean = true,
    val statusBanner: String = "",
    val errorBanner: String = "",
    val isBusy: Boolean = false,

    // System 1: Family Relations & Invites
    val relations: List<LocalRelationEntity> = emptyList(),
    val pendingIncomingInvites: List<FamilyInviteDoc> = emptyList(),
    val outgoingInvites: List<FamilyInviteDoc> = emptyList(),
    val lastCreatedInvite: FamilyInviteDoc? = null,
    val deepLinkedInviteId: String? = null,

    // System 2: Family Updates & Offline Outbox
    val familyUpdates: List<LocalFamilyUpdateEntity> = emptyList(),
    val outboxEvents: List<OutboxEventEntity> = emptyList(),

    // System 3: Reminders (AlarmManager)
    val reminderConfig: LocalReminderEntity = LocalReminderEntity(userId = ""),

    // System 4: Guardian (Perhatian Keluarga)
    val guardians: List<LocalGuardianEntity> = emptyList(),

    // System 5: SOS (Bantuan Keluarga)
    val sosEvents: List<LocalSosEventEntity> = emptyList(),

    // System 6: Privacy, Keystore Backup, Accessibility & System Reliability
    val encryptedBackupSnippet: String = "",
    val reliabilityReport: ReliabilityReport? = null,
    val largeTextEnabled: Boolean = false,
    val voiceFeedbackEnabled: Boolean = true,
    val oemGuide: OemBatteryGuide = OemBatteryHelper.currentDeviceGuide(),
    val batteryUnrestricted: Boolean = false,
    val weeklySummary: WeeklyCareSummary = WeeklyCareSummary()
)

class JagaOrangTuaViewModel(
    private val appContext: Context,
    private val dao: JagaOrangTuaDao,
    private val firestoreRepo: FirestoreFamilyRepository,
    private val cryptoManager: KeystoreCryptoManager,
    private val currentUserId: String,
    private val initialDisplayName: String,
    private val initialEmail: String
) : ViewModel() {

    private val accessibilityPrefsStore = AccessibilityPrefsStore(appContext)
    private val voiceFeedbackHelper = VoiceFeedbackHelper(appContext)

    private val _uiState = MutableStateFlow(
        MainUiState(
            userId = currentUserId,
            email = initialEmail,
            nickname = initialDisplayName.ifBlank { "Keluarga" },
            reminderConfig = LocalReminderEntity(userId = currentUserId)
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        bootstrapLocalIdentity()
        observeAccessibilityPrefs()
        observeRoomStreams()
        observeCloudStreams()
        viewModelScope.launch(Dispatchers.IO) {
            JagaFirebaseMessagingService.registerCurrentDeviceToken(appContext)
        }
    }

    private fun observeAccessibilityPrefs() {
        viewModelScope.launch {
            accessibilityPrefsStore.prefsFlow.collect { prefs ->
                _uiState.update {
                    it.copy(
                        largeTextEnabled = prefs.largeTextEnabled,
                        voiceFeedbackEnabled = prefs.voiceFeedbackEnabled,
                        batteryUnrestricted = OemBatteryHelper.isIgnoringBatteryOptimizations(appContext)
                    )
                }
            }
        }
    }

    private fun bootstrapLocalIdentity() {
        viewModelScope.launch {
            val existingLocal = dao.getProfile(currentUserId)
            val online = checkNetworkOnline()
            if (existingLocal == null) {
                val generatedCode = firestoreRepo.generateAccountCode()
                val seeded = LocalProfileEntity(
                    userId = currentUserId,
                    nickname = initialDisplayName.ifBlank { "Keluarga" }.take(80),
                    mode = "parent",
                    accountCode = generatedCode,
                    emergencyPhone = "",
                    lastSyncMillis = 0L,
                    lastSignInMillis = System.currentTimeMillis()
                )
                dao.upsertProfile(seeded)
            }
            val existingReminder = dao.getReminderConfigOnce(currentUserId)
            if (existingReminder == null) {
                val defaultReminder = LocalReminderEntity(userId = currentUserId)
                dao.upsertReminderConfig(defaultReminder)
                ReminderAlarmScheduler.syncAlarms(appContext, defaultReminder)
            }
            _uiState.update { it.copy(isOnline = online) }
            JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
        }
    }

    private fun observeRoomStreams() {
        viewModelScope.launch {
            dao.observeProfile(currentUserId).collect { local ->
                if (local != null) {
                    _uiState.update { state ->
                        state.copy(
                            nickname = local.nickname,
                            mode = local.mode,
                            accountCode = local.accountCode,
                            emergencyPhone = local.emergencyPhone
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            dao.observeActiveRelations(currentUserId).collect { rels ->
                _uiState.update { it.copy(relations = rels) }
            }
        }
        viewModelScope.launch {
            dao.observeFamilyUpdates(currentUserId).collect { updates ->
                _uiState.update {
                    it.copy(
                        familyUpdates = updates,
                        weeklySummary = computeWeeklySummary(updates, System.currentTimeMillis())
                    )
                }
            }
        }
        viewModelScope.launch {
            dao.observeOutbox(currentUserId).collect { outbox ->
                _uiState.update { it.copy(outboxEvents = outbox) }
            }
        }
        viewModelScope.launch {
            dao.observeReminderConfig(currentUserId).collect { reminder ->
                if (reminder != null) {
                    _uiState.update { it.copy(reminderConfig = reminder) }
                }
            }
        }
        viewModelScope.launch {
            dao.observeGuardians(currentUserId).collect { guardians ->
                _uiState.update { it.copy(guardians = guardians) }
            }
        }
        viewModelScope.launch {
            dao.observeSosEvents(currentUserId).collect { sosList ->
                _uiState.update { it.copy(sosEvents = sosList) }
            }
        }
    }

    private fun observeCloudStreams() {
        // 1. Cloud Profile
        viewModelScope.launch {
            firestoreRepo.observeUserProfile(currentUserId)
                .catch { handleStreamError("profil", it) }
                .collect { doc ->
                    if (doc != null) {
                        dao.upsertProfile(
                            LocalProfileEntity(
                                userId = currentUserId,
                                nickname = doc.nickname,
                                mode = doc.mode,
                                accountCode = doc.accountCode,
                                emergencyPhone = doc.emergencyPhone,
                                lastSyncMillis = doc.lastSyncAt?.toDate()?.time ?: System.currentTimeMillis(),
                                lastSignInMillis = System.currentTimeMillis()
                            )
                        )
                        _uiState.update { it.copy(profileSavedOnCloud = true, isOnline = true) }
                        JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
                    }
                }
        }

        // 2. Cloud Invites
        viewModelScope.launch {
            firestoreRepo.observeInvites(currentUserId)
                .catch { handleStreamError("undangan", it) }
                .collect { invites ->
                    val incoming = invites.filter { it.recipientUid == currentUserId && it.status == "pending" }
                    val outgoing = invites.filter { it.inviterUid == currentUserId }
                    _uiState.update {
                        it.copy(
                            pendingIncomingInvites = incoming,
                            outgoingInvites = outgoing
                        )
                    }
                }
        }

        // 3. Cloud Relations
        viewModelScope.launch {
            firestoreRepo.observeRelations(currentUserId)
                .catch { handleStreamError("relasi keluarga", it) }
                .collect { cloudRels ->
                    syncRelationsToRoom(cloudRels)
                }
        }

        // 4. Cloud Family Updates
        viewModelScope.launch {
            firestoreRepo.observeFamilyUpdates(currentUserId)
                .catch { handleStreamError("kabar keluarga", it) }
                .collect { cloudUpdates ->
                    syncFamilyUpdatesToRoom(cloudUpdates)
                }
        }

        // 5. Cloud Reminders
        viewModelScope.launch {
            firestoreRepo.observeReminderConfig(currentUserId)
                .catch { handleStreamError("pengingat", it) }
                .collect { doc ->
                    if (doc != null) {
                        val entity = LocalReminderEntity(
                            userId = currentUserId,
                            morningEveningEnabled = doc.morningEveningEnabled,
                            mealReminderEnabled = doc.mealReminderEnabled,
                            medicationTime = doc.medicationTime,
                            lastMorningConfirmDate = doc.lastMorningConfirmDate,
                            lastMealConfirmDate = doc.lastMealConfirmDate,
                            lastMedConfirmDate = doc.lastMedConfirmDate,
                            lastEveningConfirmDate = doc.lastEveningConfirmDate,
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                        dao.upsertReminderConfig(entity)
                        ReminderAlarmScheduler.syncAlarms(appContext, entity)
                    }
                }
        }

        // 6. Cloud Guardian
        viewModelScope.launch {
            firestoreRepo.observeGuardianConfigs(currentUserId)
                .catch { handleStreamError("Guardian", it) }
                .collect { list ->
                    syncGuardiansToRoom(list)
                }
        }

        // 7. Cloud SOS Events
        viewModelScope.launch {
            firestoreRepo.observeSosEvents(currentUserId)
                .catch { handleStreamError("SOS", it) }
                .collect { list ->
                    syncSosToRoom(list)
                }
        }
    }

    private fun handleStreamError(label: String, error: Throwable) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Stream error observing $label", rootError)
        val online = checkNetworkOnline()
        _uiState.update {
            it.copy(
                isOnline = online,
                errorBanner = if (!online) {
                    "Mode offline aktif. Data lokal tetap tersedia dan antrean akan tersinkron saat internet kembali."
                } else {
                    "Kendala sinkronisasi $label: ${rootError.localizedMessage ?: "coba muat ulang"}"
                }
            )
        }
    }

    private suspend fun syncRelationsToRoom(cloudRels: List<FamilyRelationDoc>) {
        val entities = cloudRels.map {
            LocalRelationEntity(
                relationId = it.id,
                ownerUid = currentUserId,
                parentUid = it.parentUid,
                parentName = it.parentName,
                childUid = it.childUid,
                childName = it.childName,
                status = it.status,
                updatedAtMillis = it.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
            )
        }
        dao.clearRelations(currentUserId)
        if (entities.isNotEmpty()) dao.upsertRelations(entities)
    }

    private suspend fun syncFamilyUpdatesToRoom(cloudUpdates: List<FamilyUpdateDoc>) {
        val entities = cloudUpdates.map {
            LocalFamilyUpdateEntity(
                updateId = it.id,
                ownerUid = currentUserId,
                relationId = it.relationId,
                senderUid = it.senderUid,
                senderName = it.senderName,
                kind = it.kind,
                message = it.message,
                dueAtMillis = it.dueAtMillis,
                createdAtMillis = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                synced = true
            )
        }
        if (entities.isNotEmpty()) dao.upsertFamilyUpdates(entities)
        JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
    }

    private suspend fun syncGuardiansToRoom(docs: List<GuardianConfigDoc>) {
        val entities = docs.map {
            LocalGuardianEntity(
                parentUid = it.parentUid,
                ownerUid = currentUserId,
                parentName = it.parentName,
                primaryChildUid = it.primaryChildUid,
                primaryChildName = it.primaryChildName,
                backupChildUid = it.backupChildUid,
                backupChildName = it.backupChildName,
                timezoneId = it.timezoneId,
                enabled = it.enabled,
                escalationState = it.escalationState,
                lastCheckInMillis = it.lastCheckInMillis,
                lastSyncMillis = it.lastSyncMillis
            )
        }
        dao.clearGuardians(currentUserId)
        if (entities.isNotEmpty()) dao.upsertGuardians(entities)
    }

    private suspend fun syncSosToRoom(docs: List<SosEventDoc>) {
        val entities = docs.map {
            LocalSosEventEntity(
                eventId = it.id,
                ownerUid = currentUserId,
                parentUid = it.parentUid,
                parentName = it.parentName,
                primaryChildUid = it.primaryChildUid,
                backupChildUid = it.backupChildUid,
                status = it.status,
                note = it.note,
                handledByName = it.handledByName,
                createdAtMillis = it.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                synced = true
            )
        }
        if (entities.isNotEmpty()) dao.upsertSosEvents(entities)
    }

    // --- USER ACTIONS ---

    fun clearBanners() {
        _uiState.update { it.copy(statusBanner = "", errorBanner = "") }
    }

    fun setDeepLinkedInvite(inviteId: String?) {
        if (!inviteId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    deepLinkedInviteId = inviteId,
                    statusBanner = "Link undangan keluarga terdeteksi ($inviteId). Periksa panel Undangan Keluarga."
                )
            }
        }
    }

    fun saveProfile(nickname: String, mode: String, emergencyPhone: String) {
        viewModelScope.launch {
            val cleanName = nickname.trim().take(80)
            if (cleanName.isEmpty()) {
                _uiState.update { it.copy(errorBanner = "Nama panggilan wajib diisi.") }
                return@launch
            }
            val cleanPhone = emergencyPhone.trim().take(21)
            val currentCode = _uiState.value.accountCode.ifBlank { firestoreRepo.generateAccountCode() }

            // Always persist locally first (Offline First)
            dao.upsertProfile(
                LocalProfileEntity(
                    userId = currentUserId,
                    nickname = cleanName,
                    mode = mode,
                    accountCode = currentCode,
                    emergencyPhone = cleanPhone,
                    lastSyncMillis = System.currentTimeMillis(),
                    lastSignInMillis = System.currentTimeMillis()
                )
            )
            JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)

            _uiState.update { it.copy(isBusy = true, errorBanner = "") }
            val result = firestoreRepo.ensureAndSaveProfile(cleanName, mode, cleanPhone, currentCode)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        isBusy = false,
                        profileSavedOnCloud = true,
                        accountCode = result.getOrNull()?.accountCode ?: currentCode,
                        statusBanner = "Profil tersimpan dan kode akun siap dibagikan ke keluarga."
                    )
                } else {
                    state.copy(
                        isBusy = false,
                        statusBanner = "Profil tersimpan lokal. Sinkronisasi cloud tertunda (${result.exceptionOrNull()?.localizedMessage ?: "offline"})."
                    )
                }
            }
        }
    }

    fun createFamilyInvite(inviterRole: String, recipientCode: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = "", statusBanner = "") }
            // Ensure inviter profile exists in cloud first
            val s = _uiState.value
            if (!s.profileSavedOnCloud) {
                firestoreRepo.ensureAndSaveProfile(s.nickname, s.mode, s.emergencyPhone, s.accountCode)
            }
            val result = firestoreRepo.createInviteByAccountCode(
                inviterName = s.nickname,
                inviterRole = inviterRole,
                recipientCodeRaw = recipientCode
            )
            _uiState.update { state ->
                if (result.isSuccess) {
                    val created = result.getOrNull()
                    state.copy(
                        isBusy = false,
                        lastCreatedInvite = created,
                        statusBanner = "Undangan keluarga dibuat (berlaku 24 jam). Bagikan link atau QR ke keluarga."
                    )
                } else {
                    state.copy(
                        isBusy = false,
                        errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal membuat undangan."
                    )
                }
            }
        }
    }

    fun respondToInvite(invite: FamilyInviteDoc, accept: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, errorBanner = "") }
            val result = firestoreRepo.respondToInvite(invite, accept, _uiState.value.nickname)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        isBusy = false,
                        deepLinkedInviteId = null,
                        statusBanner = if (accept) {
                            "Hubungan keluarga dengan ${invite.inviterName} berhasil disetujui."
                        } else {
                            "Undangan dari ${invite.inviterName} ditolak."
                        }
                    )
                } else {
                    state.copy(
                        isBusy = false,
                        errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal memproses undangan."
                    )
                }
            }
        }
    }

    fun cancelInvite(inviteId: String) {
        viewModelScope.launch {
            val result = firestoreRepo.cancelInvite(inviteId)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        lastCreatedInvite = if (state.lastCreatedInvite?.id == inviteId) null else state.lastCreatedInvite,
                        statusBanner = "Undangan berhasil dibatalkan."
                    )
                } else {
                    state.copy(errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal membatalkan undangan.")
                }
            }
        }
    }

    fun severRelation(relationId: String) {
        viewModelScope.launch {
            val result = firestoreRepo.severRelation(relationId)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(statusBanner = "Hubungan keluarga telah diputus.")
                } else {
                    state.copy(errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal memutus hubungan.")
                }
            }
        }
    }

    /**
     * Offline-First Check-In / Family Update:
     * Writes immediately to Room + Outbox, updates Native Smart Widget,
     * and attempts instant sync or queues WorkManager when offline.
     */
    fun sendFamilyUpdate(
        relationId: String?,
        kind: String,
        message: String,
        dueAtMillis: Long = 0L
    ) {
        viewModelScope.launch {
            val state = _uiState.value
            val selectedRel = state.relations.firstOrNull { it.relationId == relationId }
                ?: state.relations.firstOrNull()
            val now = System.currentTimeMillis()
            val clientEventId = "evt_${UUID.randomUUID().toString().replace("-", "").take(14)}"

            if (selectedRel == null) {
                // Save locally so user can still log check-in even before linking a family member
                dao.upsertFamilyUpdate(
                    LocalFamilyUpdateEntity(
                        updateId = "loc_$clientEventId",
                        ownerUid = currentUserId,
                        relationId = "local_self",
                        senderUid = currentUserId,
                        senderName = state.nickname,
                        kind = kind,
                        message = message.take(240),
                        dueAtMillis = dueAtMillis,
                        createdAtMillis = now,
                        synced = false
                    )
                )
                JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
                _uiState.update {
                    it.copy(statusBanner = "Kabar dicatat lokal. Hubungkan anggota keluarga agar kabar otomatis terkirim.")
                }
                return@launch
            }

            val participantsCsv = "${selectedRel.parentUid},${selectedRel.childUid}"
            val localItem = LocalFamilyUpdateEntity(
                updateId = "upd_$clientEventId",
                ownerUid = currentUserId,
                relationId = selectedRel.relationId,
                senderUid = currentUserId,
                senderName = state.nickname,
                kind = kind,
                message = message.take(240),
                dueAtMillis = dueAtMillis,
                createdAtMillis = now,
                synced = false
            )
            val outboxEvent = OutboxEventEntity(
                clientEventId = clientEventId,
                ownerUid = currentUserId,
                eventType = "FAMILY_UPDATE",
                relationId = selectedRel.relationId,
                targetUidsCsv = participantsCsv,
                kind = kind,
                message = message.take(240),
                dueAtMillis = dueAtMillis,
                createdAtMillis = now
            )

            dao.upsertFamilyUpdate(localItem)
            dao.enqueueOutbox(outboxEvent)
            JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
            speakIfEnabled(
                when (kind) {
                    "checkin_ok" -> "Kabar sehat sudah dicatat dan dikirim ke keluarga."
                    "meal_done" -> "Konfirmasi sudah makan sudah dikirim ke keluarga."
                    "med_done" -> "Konfirmasi minum obat sudah dikirim ke keluarga."
                    "greeting" -> "Sapaan hangat sudah dikirim ke keluarga."
                    else -> "Kabar keluarga sudah dicatat."
                }
            )

            // If this is a parent check-in and Guardian is active, refresh Guardian lastCheckInMillis
            val ownGuardian = state.guardians.firstOrNull { it.parentUid == currentUserId && it.enabled }
            if (ownGuardian != null && kind in setOf("checkin_ok", "meal_done", "med_done")) {
                firestoreRepo.saveGuardianConfig(
                    parentName = ownGuardian.parentName,
                    primaryChildUid = ownGuardian.primaryChildUid,
                    primaryChildName = ownGuardian.primaryChildName,
                    backupChildUid = ownGuardian.backupChildUid,
                    backupChildName = ownGuardian.backupChildName,
                    timezoneId = ownGuardian.timezoneId,
                    enabled = true,
                    escalationState = "normal",
                    lastCheckInMillis = now
                )
            }

            flushOutboxNow(silentIfEmpty = false)
        }
    }

    fun flushOutboxNow(silentIfEmpty: Boolean = false) {
        viewModelScope.launch {
            val pending = dao.getOutboxOnce(currentUserId)
            val online = checkNetworkOnline()
            _uiState.update { it.copy(isOnline = online) }

            if (pending.isEmpty()) {
                if (!silentIfEmpty) {
                    _uiState.update { it.copy(statusBanner = "Semua kabar sudah tersinkron dengan keluarga.") }
                }
                return@launch
            }
            if (!online) {
                FamilySyncWorker.enqueueImmediateSync(appContext)
                _uiState.update {
                    it.copy(statusBanner = "Tersimpan di antrean offline (${pending.size} item). Akan otomatis terkirim saat internet aktif.")
                }
                return@launch
            }

            var syncedCount = 0
            var failedCount = 0
            for (event in pending) {
                val res = firestoreRepo.pushOutboxEvent(event, _uiState.value.nickname)
                if (res.isSuccess) {
                    dao.removeOutboxEvent(event.clientEventId)
                    when (event.eventType) {
                        "FAMILY_UPDATE" -> dao.markFamilyUpdateSynced("upd_${event.clientEventId}")
                        "SOS_EVENT" -> dao.markSosEventSynced("sos_${event.clientEventId}")
                    }
                    syncedCount++
                } else {
                    dao.markOutboxRetry(event.clientEventId, res.exceptionOrNull()?.localizedMessage ?: "Gagal")
                    failedCount++
                }
            }
            if (failedCount > 0) {
                FamilySyncWorker.enqueueImmediateSync(appContext)
            }
            JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
            _uiState.update {
                it.copy(
                    statusBanner = if (failedCount == 0) {
                        "Kabar berhasil terkirim & tersinkron ($syncedCount item)."
                    } else {
                        "Terkirim $syncedCount, masih menunggu antrean $failedCount item."
                    }
                )
            }
        }
    }

    fun discardLocalOutbox() {
        viewModelScope.launch {
            dao.clearOutbox(currentUserId)
            JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
            _uiState.update { it.copy(statusBanner = "Antrean lokal berhasil dikosongkan.") }
        }
    }

    // --- SYSTEM 3: REMINDERS (AlarmManager) ---

    fun updateReminderSettings(
        morningEveningEnabled: Boolean,
        mealReminderEnabled: Boolean,
        medicationTime: String
    ) {
        viewModelScope.launch {
            val cleanMed = medicationTime.trim()
            if (cleanMed.isNotEmpty() && !cleanMed.matches(Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$"))) {
                _uiState.update { it.copy(errorBanner = "Format jam obat harus HH:mm, misalnya 08:30.") }
                return@launch
            }
            val current = _uiState.value.reminderConfig
            val updated = current.copy(
                userId = currentUserId,
                morningEveningEnabled = morningEveningEnabled,
                mealReminderEnabled = mealReminderEnabled,
                medicationTime = cleanMed,
                updatedAtMillis = System.currentTimeMillis()
            )
            dao.upsertReminderConfig(updated)
            ReminderAlarmScheduler.syncAlarms(appContext, updated)

            firestoreRepo.saveReminderConfig(
                ReminderConfigDoc(
                    userId = currentUserId,
                    morningEveningEnabled = updated.morningEveningEnabled,
                    mealReminderEnabled = updated.mealReminderEnabled,
                    medicationTime = updated.medicationTime,
                    lastMorningConfirmDate = updated.lastMorningConfirmDate,
                    lastMealConfirmDate = updated.lastMealConfirmDate,
                    lastMedConfirmDate = updated.lastMedConfirmDate,
                    lastEveningConfirmDate = updated.lastEveningConfirmDate
                )
            )
            _uiState.update {
                it.copy(
                    errorBanner = "",
                    statusBanner = "Jadwal AlarmManager diperbarui dan aktif walau aplikasi ditutup."
                )
            }
        }
    }

    fun confirmReminderSlot(slot: String) {
        viewModelScope.launch {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val current = _uiState.value.reminderConfig
            val updated = when (slot) {
                "morning" -> current.copy(lastMorningConfirmDate = today)
                "meal" -> current.copy(lastMealConfirmDate = today)
                "med" -> current.copy(lastMedConfirmDate = today)
                "evening" -> current.copy(lastEveningConfirmDate = today)
                else -> current
            }.copy(userId = currentUserId, updatedAtMillis = System.currentTimeMillis())

            dao.upsertReminderConfig(updated)
            firestoreRepo.saveReminderConfig(
                ReminderConfigDoc(
                    userId = currentUserId,
                    morningEveningEnabled = updated.morningEveningEnabled,
                    mealReminderEnabled = updated.mealReminderEnabled,
                    medicationTime = updated.medicationTime,
                    lastMorningConfirmDate = updated.lastMorningConfirmDate,
                    lastMealConfirmDate = updated.lastMealConfirmDate,
                    lastMedConfirmDate = updated.lastMedConfirmDate,
                    lastEveningConfirmDate = updated.lastEveningConfirmDate
                )
            )

            // Also broadcast family check-in update for this confirmation
            val (kind, msg) = when (slot) {
                "morning" -> "checkin_ok" to "Kabar pagi 07.00 dikonfirmasi: saya sehat & baik."
                "meal" -> "meal_done" to "Pengingat makan 12.00 dikonfirmasi: sudah makan siang."
                "med" -> "med_done" to "Pengingat obat (${current.medicationTime}) dikonfirmasi: sudah minum obat."
                else -> "checkin_ok" to "Kabar malam 20.00 dikonfirmasi: siap beristirahat."
            }
            sendFamilyUpdate(relationId = null, kind = kind, message = msg)
        }
    }

    // --- SYSTEM 4: GUARDIAN (Perhatian Keluarga) ---

    fun setGuardianEnabled(
        enabled: Boolean,
        primaryChildUid: String,
        primaryChildName: String,
        backupChildUid: String,
        backupChildName: String,
        timezoneId: String
    ) {
        viewModelScope.launch {
            if (enabled && primaryChildUid.isBlank()) {
                _uiState.update { it.copy(errorBanner = "Pilih Anak Utama terlebih dahulu untuk mengaktifkan Guardian.") }
                return@launch
            }
            _uiState.update { it.copy(isBusy = true, errorBanner = "") }
            val result = firestoreRepo.saveGuardianConfig(
                parentName = _uiState.value.nickname,
                primaryChildUid = primaryChildUid,
                primaryChildName = primaryChildName,
                backupChildUid = backupChildUid,
                backupChildName = backupChildName,
                timezoneId = timezoneId,
                enabled = enabled,
                escalationState = "normal",
                lastCheckInMillis = System.currentTimeMillis()
            )
            if (enabled) {
                GuardianCheckWorker.schedulePeriodicCheck(appContext)
            }
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        isBusy = false,
                        statusBanner = if (enabled) {
                            "Guardian diaktifkan dengan persetujuan Anda (07.00 & 20.00, tanpa pemantauan lokasi)."
                        } else {
                            "Guardian dinonaktifkan."
                        }
                    )
                } else {
                    state.copy(
                        isBusy = false,
                        errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal menyimpan pengaturan Guardian."
                    )
                }
            }
        }
    }

    fun acknowledgeGuardian(parentUid: String) {
        viewModelScope.launch {
            val result = firestoreRepo.acknowledgeGuardianAlert(parentUid)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(statusBanner = "Status perhatian keluarga ditandai sudah ditangani.")
                } else {
                    state.copy(errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal memperbarui Guardian.")
                }
            }
        }
    }

    // --- SYSTEM 5: SOS (Bantuan Keluarga) ---

    fun sendConfirmedSos(
        primaryChildUid: String,
        backupChildUid: String,
        note: String
    ) {
        viewModelScope.launch {
            if (primaryChildUid.isBlank()) {
                _uiState.update { it.copy(errorBanner = "Pilih Anak Utama terlebih dahulu sebelum mengirim SOS.") }
                return@launch
            }
            val now = System.currentTimeMillis()
            val clientEventId = "sos_${UUID.randomUUID().toString().replace("-", "").take(14)}"
            val participants = listOfNotNull(
                currentUserId,
                primaryChildUid.takeIf { it.isNotBlank() },
                backupChildUid.takeIf { it.isNotBlank() && it != primaryChildUid }
            ).distinct()
            val cleanNote = note.trim().take(200).ifBlank { "Saya membutuhkan bantuan keluarga sekarang." }

            dao.upsertSosEvent(
                LocalSosEventEntity(
                    eventId = "sos_$clientEventId",
                    ownerUid = currentUserId,
                    parentUid = currentUserId,
                    parentName = _uiState.value.nickname,
                    primaryChildUid = primaryChildUid,
                    backupChildUid = backupChildUid,
                    status = "active",
                    note = cleanNote,
                    handledByName = "",
                    createdAtMillis = now,
                    synced = false
                )
            )
            dao.enqueueOutbox(
                OutboxEventEntity(
                    clientEventId = clientEventId,
                    ownerUid = currentUserId,
                    eventType = "SOS_EVENT",
                    relationId = "",
                    targetUidsCsv = participants.joinToString(","),
                    kind = "sos",
                    message = cleanNote,
                    dueAtMillis = 0L,
                    createdAtMillis = now
                )
            )
            NotificationHelper.postNotification(
                context = appContext,
                channelId = NotificationHelper.CHANNEL_SOS,
                notificationId = 6001,
                title = "Permintaan Bantuan Keluarga (SOS) Dicatat",
                body = "Permintaan bantuan Anda sedang dikirim ke keluarga. Jika mendesak, tekan tombol Buka Telepon.",
                openTab = "sos"
            )
            speakIfEnabled("Permintaan bantuan keluarga sudah dikirim. Jika mendesak, silakan tekan tombol Buka Telepon.")
            flushOutboxNow(silentIfEmpty = false)
        }
    }

    fun resolveSos(eventId: String, newStatus: String) {
        viewModelScope.launch {
            val result = firestoreRepo.updateSosStatus(eventId, newStatus, _uiState.value.nickname)
            _uiState.update { state ->
                if (result.isSuccess) {
                    state.copy(
                        statusBanner = if (newStatus == "resolved") {
                            "Status SOS ditandai selesai ditangani."
                        } else {
                            "Anda menandai sedang menangani permintaan SOS ini."
                        }
                    )
                } else {
                    state.copy(errorBanner = result.exceptionOrNull()?.localizedMessage ?: "Gagal memperbarui status SOS.")
                }
            }
        }
    }

    // --- SYSTEM 6: KEYSTORE ENCRYPTED BACKUP, RELIABILITY CHECK & ACCOUNT ERASURE ---

    fun generateEncryptedBackup() {
        viewModelScope.launch {
            val s = _uiState.value
            val payloadJson = JSONObject().apply {
                put("version", "0.9.0-qa")
                put("exportedAt", System.currentTimeMillis())
                put("nickname", s.nickname)
                put("mode", s.mode)
                put("accountCode", s.accountCode)
                put("emergencyPhone", s.emergencyPhone)
                put("morningEveningEnabled", s.reminderConfig.morningEveningEnabled)
                put("mealReminderEnabled", s.reminderConfig.mealReminderEnabled)
                put("medicationTime", s.reminderConfig.medicationTime)
            }.toString()

            val encrypted = withContext(Dispatchers.Default) {
                cryptoManager.encrypt(payloadJson)
            }
            _uiState.update {
                it.copy(
                    encryptedBackupSnippet = encrypted,
                    statusBanner = "Cadangan lokal terenkripsi AES-256-GCM (Android Keystore) berhasil dibuat."
                )
            }
        }
    }

    fun verifyAndRestoreEncryptedBackup(cipherText: String) {
        viewModelScope.launch {
            try {
                val decrypted = withContext(Dispatchers.Default) {
                    cryptoManager.decrypt(cipherText.trim())
                }
                val validated = BackupPayloadValidator.parseAndValidate(decrypted).getOrElse { err ->
                    _uiState.update {
                        it.copy(errorBanner = err.message ?: "Isi cadangan tidak valid.")
                    }
                    return@launch
                }

                saveProfile(validated.nickname, validated.mode, validated.emergencyPhone)
                updateReminderSettings(
                    validated.morningEveningEnabled,
                    validated.mealReminderEnabled,
                    validated.medicationTime
                )
                _uiState.update {
                    it.copy(
                        errorBanner = "",
                        statusBanner = "Cadangan terenkripsi valid & berhasil dipulihkan untuk ${validated.nickname}."
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(errorBanner = "Gagal mendekripsi cadangan: pastikan kunci perangkat sama dan teks utuh.")
                }
            }
        }
    }

    fun runSystemReliabilityCheck() {
        viewModelScope.launch {
            val roomOk = try {
                dao.getProfile(currentUserId) != null
            } catch (_: Exception) {
                false
            }
            val keystoreOk = withContext(Dispatchers.Default) { cryptoManager.verifySelfTest() }
            val channelsOk = NotificationHelper.areChannelsRegistered(appContext)
            val notifPermOk = NotificationHelper.hasNotificationPermission(appContext)
            val batteryUnrestricted = OemBatteryHelper.isIgnoringBatteryOptimizations(appContext)
            val oemGuide = OemBatteryHelper.currentDeviceGuide()
            val online = checkNetworkOnline()
            val pendingCount = dao.countPendingOutbox(currentUserId)
            val widgetIds = try {
                AppWidgetManager.getInstance(appContext).getAppWidgetIds(
                    ComponentName(appContext, JagaOrangTuaWidgetProvider::class.java)
                )
            } catch (_: Exception) {
                IntArray(0)
            }

            val summary = buildString {
                append("Room SQLite: ${if (roomOk) "OK" else "GAGAL"} | ")
                append("Keystore AES-256-GCM: ${if (keystoreOk) "OK" else "GAGAL"} | ")
                append("Channel Notifikasi: ${if (channelsOk) "OK" else "BELUM"} | ")
                append("Izin Notifikasi: ${if (notifPermOk) "AKTIF" else "PERLU IZIN"} | ")
                append("Baterai OEM (${oemGuide.brandLabel}): ${if (batteryUnrestricted) "TIDAK DIBATASI" else "PERLU ATUR"} | ")
                append("Jaringan: ${if (online) "ONLINE" else "OFFLINE"} | ")
                append("Antrean Outbox: $pendingCount | ")
                append("Widget Terpasang: ${widgetIds.size}")
            }

            _uiState.update {
                it.copy(
                    isOnline = online,
                    batteryUnrestricted = batteryUnrestricted,
                    oemGuide = oemGuide,
                    reliabilityReport = ReliabilityReport(
                        checkedAtMillis = System.currentTimeMillis(),
                        roomOk = roomOk,
                        keystoreOk = keystoreOk,
                        channelsOk = channelsOk,
                        notificationPermissionOk = notifPermOk,
                        batteryUnrestricted = batteryUnrestricted,
                        oemGuide = oemGuide,
                        networkOnline = online,
                        widgetInstalledCount = widgetIds.size,
                        pendingOutboxCount = pendingCount,
                        summaryText = summary
                    ),
                    statusBanner = "Pemeriksaan sistem selesai."
                )
            }
        }
    }

    fun setLargeTextEnabled(enabled: Boolean) {
        viewModelScope.launch {
            accessibilityPrefsStore.setLargeTextEnabled(enabled)
            _uiState.update {
                it.copy(statusBanner = if (enabled) "Mode Huruf Ekstra Besar diaktifkan." else "Ukuran teks kembali ke standar.")
            }
        }
    }

    fun setVoiceFeedbackEnabled(enabled: Boolean) {
        viewModelScope.launch {
            accessibilityPrefsStore.setVoiceFeedbackEnabled(enabled)
            if (enabled) {
                voiceFeedbackHelper.speak("Konfirmasi suara Jaga Orang Tua aktif.")
            }
            _uiState.update {
                it.copy(statusBanner = if (enabled) "Konfirmasi suara offline diaktifkan." else "Konfirmasi suara dimatikan.")
            }
        }
    }

    fun testVoiceFeedback() {
        voiceFeedbackHelper.speak("Halo ${_uiState.value.nickname}, konfirmasi suara Jaga Orang Tua siap membantu Anda.")
        _uiState.update { it.copy(statusBanner = "Memutar uji konfirmasi suara Bahasa Indonesia...") }
    }

    private fun speakIfEnabled(message: String) {
        if (_uiState.value.voiceFeedbackEnabled) {
            voiceFeedbackHelper.speak(message)
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceFeedbackHelper.shutdown()
    }

    suspend fun eraseAccountAndAllData(confirmPhrase: String): Result<Unit> {
        if (confirmPhrase.trim() != "HAPUS AKUN") {
            val err = IllegalArgumentException("Ketik persis HAPUS AKUN untuk mengonfirmasi penghapusan.")
            _uiState.update { it.copy(errorBanner = err.message ?: "") }
            return Result.failure(err)
        }
        val user = Firebase.auth.currentUser
        if (user == null) {
            return Result.failure(IllegalStateException("Sesi akun tidak ditemukan."))
        }
        val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
        if ((System.currentTimeMillis() - lastSignIn) > 5L * 60L * 1000L) {
            val err = IllegalStateException(
                "Demi keamanan, keluar lalu masuk kembali dengan Google (maksimal 5 menit terakhir) sebelum menghapus akun."
            )
            _uiState.update { it.copy(errorBanner = err.message ?: "") }
            return Result.failure(err)
        }

        _uiState.update { it.copy(isBusy = true, errorBanner = "") }
        val serverRes = firestoreRepo.eraseServerAccountData(_uiState.value.accountCode)
        if (serverRes.isFailure) {
            _uiState.update {
                it.copy(
                    isBusy = false,
                    errorBanner = "Gagal menghapus data server: ${serverRes.exceptionOrNull()?.localizedMessage}"
                )
            }
            return serverRes
        }

        ReminderAlarmScheduler.cancelAllAlarms(appContext)
        dao.purgeAllUserData(currentUserId)
        JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)

        return try {
            user.delete().await()
            _uiState.update { it.copy(isBusy = false) }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isBusy = false,
                    errorBanner = "Data keluarga sudah dihapus. Masuk ulang dengan Google untuk mencabut akun auth: ${e.localizedMessage}"
                )
            }
            Result.failure(e)
        }
    }

    suspend fun clearLocalSessionForSignOut() {
        JagaFirebaseMessagingService.unregisterCurrentDeviceToken(appContext)
        ReminderAlarmScheduler.cancelAllAlarms(appContext)
        dao.purgeAllUserData(currentUserId)
        JagaOrangTuaWidgetProvider.requestWidgetRefresh(appContext)
    }

    private fun checkNetworkOnline(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    companion object {
        private const val TAG = "JagaOrangTuaVM"
        private const val SEVEN_DAYS_MILLIS = 7L * 24L * 60L * 60L * 1000L

        fun computeWeeklySummary(
            updates: List<LocalFamilyUpdateEntity>,
            nowMillis: Long
        ): WeeklyCareSummary {
            val cutoff = nowMillis - SEVEN_DAYS_MILLIS
            val recent = updates.filter { it.createdAtMillis >= cutoff }
            return WeeklyCareSummary(
                checkInCount = recent.count { it.kind == "checkin_ok" },
                mealCount = recent.count { it.kind == "meal_done" },
                medCount = recent.count { it.kind == "med_done" },
                totalEvents = recent.size
            )
        }
    }
}
