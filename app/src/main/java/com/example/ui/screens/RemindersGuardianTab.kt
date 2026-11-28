package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.platform.NotificationHelper
import com.example.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemindersGuardianTab(
    state: MainUiState,
    onSaveReminderSettings: (morningEvening: Boolean, meal: Boolean, medTime: String) -> Unit,
    onConfirmReminderSlot: (slot: String) -> Unit,
    onSetGuardianEnabled: (
        enabled: Boolean,
        primaryUid: String,
        primaryName: String,
        backupUid: String,
        backupName: String,
        timezoneId: String
    ) -> Unit,
    onAcknowledgeGuardian: (parentUid: String) -> Unit
) {
    val context = LocalContext.current
    var notifGranted by remember { mutableStateOf(NotificationHelper.hasNotificationPermission(context)) }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
    }

    var morningEvening by remember(state.reminderConfig) { mutableStateOf(state.reminderConfig.morningEveningEnabled) }
    var mealEnabled by remember(state.reminderConfig) { mutableStateOf(state.reminderConfig.mealReminderEnabled) }
    var medTime by remember(state.reminderConfig) { mutableStateOf(state.reminderConfig.medicationTime) }

    val childRelations = remember(state.relations, state.userId) {
        state.relations.filter { it.parentUid == state.userId }
    }
    val ownGuardian = remember(state.guardians, state.userId) {
        state.guardians.firstOrNull { it.parentUid == state.userId }
    }

    var primaryChildUid by remember(childRelations, ownGuardian) {
        mutableStateOf(ownGuardian?.primaryChildUid?.ifBlank { null } ?: childRelations.firstOrNull()?.childUid ?: "")
    }
    var backupChildUid by remember(childRelations, ownGuardian) {
        mutableStateOf(ownGuardian?.backupChildUid ?: "")
    }
    var timezoneId by remember(ownGuardian) {
        mutableStateOf(ownGuardian?.timezoneId ?: "Asia/Jakarta")
    }

    val todayStr = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("id-ID")) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // --- SYSTEM 3: PENGINGAT SAYA (AlarmManager Native) ---
        Text(
            text = "Pengingat Saya (Android Native)",
            style = MaterialTheme.typography.headlineSmall
        )

        if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Aktifkan izin notifikasi agar alarm pengingat 07.00, obat & 20.00 berbunyi saat aplikasi ditutup.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("request_notification_permission_button")
                    ) {
                        Text("Izinkan")
                    }
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Jadwal AlarmManager & NotificationChannel", style = MaterialTheme.typography.titleMedium)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = morningEvening,
                        onCheckedChange = { morningEvening = it },
                        modifier = Modifier.testTag("reminder_morning_evening_checkbox")
                    )
                    Text(
                        text = "Aktifkan kabar pagi 07.00 dan malam 20.00",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = mealEnabled,
                        onCheckedChange = { mealEnabled = it },
                        modifier = Modifier.testTag("reminder_meal_checkbox")
                    )
                    Text(
                        text = "Pengingat makan 12.00 (opsional)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                OutlinedTextField(
                    value = medTime,
                    onValueChange = { if (it.length <= 5) medTime = it },
                    label = { Text("Waktu obat sesuai resep (opsional, HH:mm)") },
                    placeholder = { Text("Contoh: 08:30 (kosongkan jika tidak perlu)") },
                    leadingIcon = { Icon(Icons.Filled.Schedule, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_med_time_input")
                )

                Button(
                    onClick = { onSaveReminderSettings(morningEvening, mealEnabled, medTime) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_reminder_settings_button")
                ) {
                    Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Simpan & Jadwalkan Alarm")
                }

                // Today's Reminder Confirmations
                Text(
                    text = "Konfirmasi Pengingat Hari Ini",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 6.dp)
                )
                if (morningEvening) {
                    ReminderConfirmRow(
                        label = "Kabar Pagi 07.00",
                        confirmed = state.reminderConfig.lastMorningConfirmDate == todayStr,
                        tag = "confirm_morning_button",
                        onConfirm = { onConfirmReminderSlot("morning") }
                    )
                }
                if (mealEnabled) {
                    ReminderConfirmRow(
                        label = "Makan Siang 12.00",
                        confirmed = state.reminderConfig.lastMealConfirmDate == todayStr,
                        tag = "confirm_meal_button",
                        onConfirm = { onConfirmReminderSlot("meal") }
                    )
                }
                if (medTime.matches(Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$"))) {
                    ReminderConfirmRow(
                        label = "Obat Resep $medTime",
                        confirmed = state.reminderConfig.lastMedConfirmDate == todayStr,
                        tag = "confirm_med_button",
                        onConfirm = { onConfirmReminderSlot("med") }
                    )
                }
                if (morningEvening) {
                    ReminderConfirmRow(
                        label = "Kabar Malam 20.00",
                        confirmed = state.reminderConfig.lastEveningConfirmDate == todayStr,
                        tag = "confirm_evening_button",
                        onConfirm = { onConfirmReminderSlot("evening") }
                    )
                }
            }
        }

        // --- SYSTEM 4: PERHATIAN KELUARGA (GUARDIAN) ---
        Text(
            text = "Perhatian Keluarga (Guardian)",
            style = MaterialTheme.typography.headlineSmall
        )

        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Pengaturan Guardian (Persetujuan Orang Tua)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Guardian memeriksa kabar pagi 07.00 dan malam 20.00 dengan persetujuan orang tua. Tidak memantau lokasi. Tidak menjamin keselamatan. Setelah 45 menit belum dikonfirmasi, pemberitahuan tercatat untuk Anak Utama; cadangan setelah 15 menit berikutnya.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (state.mode != "child") {
                    if (childRelations.isEmpty()) {
                        Text(
                            text = "Hubungkan minimal satu Anak di tab Keluarga untuk mengaktifkan Guardian.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        Text("Anak Utama:", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            childRelations.forEach { rel ->
                                FilterChip(
                                    selected = primaryChildUid == rel.childUid,
                                    onClick = { primaryChildUid = rel.childUid },
                                    label = { Text(rel.childName) }
                                )
                            }
                        }

                        Text("Anak Cadangan (opsional):", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = backupChildUid.isBlank(),
                                onClick = { backupChildUid = "" },
                                label = { Text("Tidak ada") }
                            )
                            childRelations.filter { it.childUid != primaryChildUid }.forEach { rel ->
                                FilterChip(
                                    selected = backupChildUid == rel.childUid,
                                    onClick = { backupChildUid = rel.childUid },
                                    label = { Text(rel.childName) }
                                )
                            }
                        }

                        Text("Zona Waktu Jadwal:", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "Asia/Jakarta" to "WIB",
                                "Asia/Makassar" to "WITA",
                                "Asia/Jayapura" to "WIT"
                            ).forEach { (tz, label) ->
                                FilterChip(
                                    selected = timezoneId == tz,
                                    onClick = { timezoneId = tz },
                                    label = { Text(label) }
                                )
                            }
                        }

                        val primaryName = childRelations.firstOrNull { it.childUid == primaryChildUid }?.childName ?: ""
                        val backupName = childRelations.firstOrNull { it.childUid == backupChildUid }?.childName ?: ""

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    onSetGuardianEnabled(true, primaryChildUid, primaryName, backupChildUid, backupName, timezoneId)
                                },
                                enabled = primaryChildUid.isNotBlank() && !state.isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("guardian_enable_button")
                            ) {
                                Text("Setujui & Aktifkan")
                            }
                            if (ownGuardian?.enabled == true) {
                                OutlinedButton(
                                    onClick = {
                                        onSetGuardianEnabled(false, primaryChildUid, primaryName, backupChildUid, backupName, timezoneId)
                                    },
                                    modifier = Modifier
                                        .height(50.dp)
                                        .testTag("guardian_disable_button")
                                ) {
                                    Text("Nonaktifkan")
                                }
                            }
                        }
                    }
                }

                // Live Guardian Status List
                if (state.guardians.isNotEmpty()) {
                    Text("Kondisi Guardian Keluarga", style = MaterialTheme.typography.titleSmall)
                    state.guardians.forEach { g ->
                        val stateLabel = when (g.escalationState) {
                            "awaiting_primary" -> "Menunggu Anak Utama (>45 mnt)"
                            "escalated_backup" -> "Eskalasi Anak Cadangan (>60 mnt)"
                            "acknowledged" -> "Sudah Ditangani Anak"
                            else -> "Normal / Terpantau"
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${g.parentName} • ${if (g.enabled) "AKTIF" else "NONAKTIF"} (${g.timezoneId})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Status: $stateLabel | Utama: ${g.primaryChildName}${if (g.backupChildName.isNotBlank()) " | Cadangan: ${g.backupChildName}" else ""}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                if (g.lastSyncMillis > 0L) {
                                    Text(
                                        text = "Sinkronisasi terakhir: ${timeFmt.format(Date(g.lastSyncMillis))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (g.parentUid != state.userId && g.escalationState != "acknowledged") {
                                    OutlinedButton(
                                        onClick = { onAcknowledgeGuardian(g.parentUid) },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Konfirmasi Sudah Ditangani")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderConfirmRow(
    label: String,
    confirmed: Boolean,
    tag: String,
    onConfirm: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = label,
                tint = if (confirmed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
        if (confirmed) {
            Text(
                text = "Selesai ✓",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            OutlinedButton(
                onClick = onConfirm,
                modifier = Modifier
                    .height(48.dp)
                    .testTag(tag)
            ) {
                Text("Konfirmasi")
            }
        }
    }
}
