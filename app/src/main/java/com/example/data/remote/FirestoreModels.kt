package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nickname: String = "",
    val mode: String = "parent",
    val accountCode: String = "",
    val emergencyPhone: String = "",
    @ServerTimestamp val lastSyncAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class AccountCodeDoc(
    @DocumentId val code: String = "",
    val ownerUid: String = "",
    val nickname: String = "",
    val mode: String = "parent",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FamilyInviteDoc(
    @DocumentId val id: String = "",
    val inviterUid: String = "",
    val inviterName: String = "",
    val inviterRole: String = "child",
    val recipientUid: String = "",
    val recipientCode: String = "",
    val recipientName: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = "pending",
    val expiresAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FamilyRelationDoc(
    @DocumentId val id: String = "",
    val parentUid: String = "",
    val parentName: String = "",
    val childUid: String = "",
    val childName: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = "active",
    val createdFromInviteId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FamilyUpdateDoc(
    @DocumentId val id: String = "",
    val relationId: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val participantUids: List<String> = emptyList(),
    val kind: String = "checkin_ok",
    val message: String = "",
    val dueAtMillis: Long = 0L,
    val clientEventId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GuardianConfigDoc(
    @DocumentId val id: String = "",
    val parentUid: String = "",
    val parentName: String = "",
    val primaryChildUid: String = "",
    val primaryChildName: String = "",
    val backupChildUid: String = "",
    val backupChildName: String = "",
    val participantUids: List<String> = emptyList(),
    val timezoneId: String = "Asia/Jakarta",
    val enabled: Boolean = false,
    val primaryEscalationMinutes: Long = 45L,
    val backupEscalationMinutes: Long = 15L,
    val escalationState: String = "normal",
    val lastCheckInMillis: Long = 0L,
    val lastSyncMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SosEventDoc(
    @DocumentId val id: String = "",
    val parentUid: String = "",
    val parentName: String = "",
    val primaryChildUid: String = "",
    val backupChildUid: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = "active",
    val note: String = "",
    val handledByUid: String = "",
    val handledByName: String = "",
    val clientEventId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReminderConfigDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val morningEveningEnabled: Boolean = true,
    val mealReminderEnabled: Boolean = false,
    val medicationTime: String = "",
    val lastMorningConfirmDate: String = "",
    val lastMealConfirmDate: String = "",
    val lastMedConfirmDate: String = "",
    val lastEveningConfirmDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
