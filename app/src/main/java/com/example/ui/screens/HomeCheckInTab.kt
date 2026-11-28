package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.LocalFamilyUpdateEntity
import com.example.viewmodel.MainUiState
import com.example.viewmodel.WeeklyCareSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeCheckInTab(
    state: MainUiState,
    onSendUpdate: (relationId: String?, kind: String, message: String, dueAtMillis: Long) -> Unit,
    onSyncNow: () -> Unit,
    onDiscardOutbox: () -> Unit,
    onOpenSosTab: () -> Unit,
    onOpenFamilyTab: () -> Unit
) {
    var selectedRelationId by remember(state.relations) {
        mutableStateOf(state.relations.firstOrNull()?.relationId)
    }
    var appointmentText by remember { mutableStateOf("") }
    var customNote by remember { mutableStateOf("") }
    val timeFormat = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("id-ID")) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Greeting + Connectivity pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Halo, ${state.nickname}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val modeText = when (state.mode) {
                    "parent" -> "Mode Orang Tua"
                    "child" -> "Mode Anak"
                    else -> "Mode Orang Tua & Anak"
                }
                Text(
                    text = "$modeText • Kabar Keluarga",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                color = if (state.isOnline) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(999.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (state.isOnline) Icons.Filled.CloudDone else Icons.Filled.CloudQueue,
                        contentDescription = "Status koneksi",
                        tint = if (state.isOnline) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.isOnline) "Online" else "Offline",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.isOnline) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    )
                }
            }
        }

        // HERO: Satu Sentuhan Card (Widget First principle)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.colorScheme.tertiary
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "Satu Sentuhan, Sejuta Perhatian",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f)
                )
                Text(
                    text = if (state.mode == "child") {
                        "Sapa orang tua hari ini dengan satu sentuhan hangat."
                    } else {
                        "Kabari keluarga bahwa Anda sehat dan baik-baik saja hari ini."
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            val (kind, msg) = if (state.mode == "child") {
                                "greeting" to "Halo, semoga sehat dan bahagia hari ini. Jangan lupa istirahat ya."
                            } else {
                                "checkin_ok" to "Saya sehat dan baik-baik saja hari ini."
                            }
                            onSendUpdate(selectedRelationId, kind, msg, 0L)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1.6f)
                            .height(60.dp)
                            .testTag("one_tap_checkin_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Kirim kabar sehat",
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (state.mode == "child") "Kirim Sapaan" else "SAYA BAIK",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Button(
                        onClick = onOpenSosTab,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp)
                            .testTag("hero_sos_shortcut_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Buka panel bantuan SOS",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "SOS",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Relation selector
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
                Text(
                    text = "Pilih Keluarga & Aksi Cepat",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Antrean offline tersedia setelah akun diverifikasi. Status kabar bukan jaminan keselamatan.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (state.relations.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Belum ada keluarga terhubung.",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Hubungkan orang tua atau anak melalui kode akun dan QR undangan agar kabar langsung terkirim.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onOpenFamilyTab,
                                modifier = Modifier.testTag("goto_family_from_home")
                            ) {
                                Text("Hubungkan Keluarga Sekarang")
                            }
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        state.relations.forEach { rel ->
                            val otherName = if (rel.parentUid == state.userId) {
                                "${rel.childName} (Anak)"
                            } else {
                                "${rel.parentName} (Orang Tua)"
                            }
                            FilterChip(
                                selected = selectedRelationId == rel.relationId,
                                onClick = { selectedRelationId = rel.relationId },
                                label = { Text(otherName) }
                            )
                        }
                    }
                }

                // Quick Care Action Chips (Parent & Child modes)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.mode != "child") {
                        QuickActionButton(
                            icon = Icons.Filled.Restaurant,
                            label = "Sudah Makan",
                            tag = "quick_meal_button"
                        ) {
                            onSendUpdate(selectedRelationId, "meal_done", "Sudah makan teratur hari ini.", 0L)
                        }
                        QuickActionButton(
                            icon = Icons.Filled.Medication,
                            label = "Sudah Minum Obat",
                            tag = "quick_med_button"
                        ) {
                            onSendUpdate(selectedRelationId, "med_done", "Sudah minum obat sesuai jadwal resep.", 0L)
                        }
                        QuickActionButton(
                            icon = Icons.Filled.PhoneInTalk,
                            label = "Ingin Telepon",
                            tag = "quick_call_request_button"
                        ) {
                            onSendUpdate(selectedRelationId, "call_request", "Kalau sedang luang, mohon telepon saya ya.", 0L)
                        }
                    }
                    if (state.mode != "parent") {
                        QuickActionButton(
                            icon = Icons.Filled.CheckCircle,
                            label = "Kabar Diterima",
                            tag = "quick_ack_button"
                        ) {
                            onSendUpdate(selectedRelationId, "ack", "Terima kasih kabarnya, senang mendengar sehat!", 0L)
                        }
                        QuickActionButton(
                            icon = Icons.Filled.PhoneInTalk,
                            label = "Tanya Kabar",
                            tag = "quick_ask_button"
                        ) {
                            onSendUpdate(selectedRelationId, "greeting", "Apa kabar hari ini? Semoga selalu sehat.", 0L)
                        }
                    }
                }

                // Appointment / Custom Message (sync-due)
                OutlinedTextField(
                    value = customNote,
                    onValueChange = { if (it.length <= 200) customNote = it },
                    label = { Text("Catatan kabar atau janji (opsional)") },
                    placeholder = { Text("Contoh: Telepon sore jam 17.00") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_note_input"),
                    singleLine = true
                )
                OutlinedTextField(
                    value = appointmentText,
                    onValueChange = { if (it.length <= 40) appointmentText = it },
                    label = { Text("Waktu janji (opsional, contoh: Besok 16.00)") },
                    leadingIcon = {
                        Icon(Icons.Filled.CalendarMonth, contentDescription = "Waktu janji")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sync_due_input"),
                    singleLine = true
                )
                Button(
                    onClick = {
                        val isAppointment = appointmentText.isNotBlank()
                        val msg = buildString {
                            if (isAppointment) append("Janji (${appointmentText.trim()}): ")
                            append(customNote.trim().ifBlank { "Menjadwalkan telepon / kunjungan keluarga." })
                        }
                        val dueMillis = if (isAppointment) System.currentTimeMillis() + 3600_000L else 0L
                        onSendUpdate(
                            selectedRelationId,
                            if (isAppointment) "appointment" else "greeting",
                            msg,
                            dueMillis
                        )
                        customNote = ""
                        appointmentText = ""
                    },
                    enabled = customNote.isNotBlank() || appointmentText.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("send_custom_update_button")
                ) {
                    Text(if (appointmentText.isNotBlank()) "Kirim Janji Keluarga" else "Kirim Pesan Kabar")
                }
            }
        }

        // Offline Outbox Queue Panel
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Antrean Offline: ${state.outboxEvents.size} item",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Room SQLite + WorkManager",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onSyncNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sync_now_button")
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Perbarui Kabar")
                    }
                    if (state.outboxEvents.isNotEmpty()) {
                        OutlinedButton(
                            onClick = onDiscardOutbox,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("sync_discard_button")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = "Hapus antrean lokal", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Hapus")
                        }
                    }
                }
            }
        }

        // Weekly 7-Day Care Compliance Summary (derived from real Room/Firestore updates)
        WeeklyCareSummaryCard(summary = state.weeklySummary)

        // Family Updates History Timeline
        Text(
            text = "Riwayat Kabar Keluarga",
            style = MaterialTheme.typography.titleMedium
        )
        if (state.familyUpdates.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Text(
                    text = "Belum ada riwayat kabar. Sentuh tombol 'SAYA BAIK' di atas atau dari Widget untuk memulai.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.familyUpdates.take(20).forEach { item ->
                    FamilyUpdateCard(item = item, timeFormat = timeFormat)
                }
            }
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun FamilyUpdateCard(
    item: LocalFamilyUpdateEntity,
    timeFormat: SimpleDateFormat
) {
    val kindLabel = when (item.kind) {
        "checkin_ok" -> "Kabar Sehat"
        "meal_done" -> "Sudah Makan"
        "med_done" -> "Minum Obat"
        "call_request" -> "Ingin Telepon"
        "appointment" -> "Janji Keluarga"
        "ack" -> "Diterima"
        else -> "Sapaan"
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = kindLabel,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${item.senderName} • $kindLabel",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = if (item.synced) "Tersinkron" else "Antrean",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.synced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                    )
                }
                Text(
                    text = item.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = timeFormat.format(Date(item.createdAtMillis)),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WeeklyCareSummaryCard(summary: WeeklyCareSummary) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .testTag("weekly_care_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Insights,
                    contentDescription = "Ringkasan 7 hari terakhir",
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Ringkasan 7 Hari Terakhir",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Rekap otomatis dari kabar sehat, makan & minum obat keluarga.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeeklyMetricTile(
                    label = "Kabar Sehat",
                    count = summary.checkInCount,
                    modifier = Modifier.weight(1f)
                )
                WeeklyMetricTile(
                    label = "Makan",
                    count = summary.mealCount,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WeeklyMetricTile(
                    label = "Minum Obat",
                    count = summary.medCount,
                    modifier = Modifier.weight(1f)
                )
                WeeklyMetricTile(
                    label = "Total Kabar",
                    count = summary.totalEvents,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun WeeklyMetricTile(
    label: String,
    count: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

