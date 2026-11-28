package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.security.PhoneSanitizer
import com.example.viewmodel.MainUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SosHelpTab(
    state: MainUiState,
    onSendConfirmedSos: (primaryChildUid: String, backupChildUid: String, note: String) -> Unit,
    onResolveSos: (eventId: String, newStatus: String) -> Unit,
    onRefreshSos: () -> Unit
) {
    val context = LocalContext.current
    val childRelations = remember(state.relations, state.userId) {
        state.relations.filter { it.parentUid == state.userId }
    }
    var primaryChildUid by remember(childRelations) {
        mutableStateOf(childRelations.firstOrNull()?.childUid ?: "")
    }
    var backupChildUid by remember(childRelations) {
        mutableStateOf(childRelations.getOrNull(1)?.childUid ?: "")
    }
    var sosNote by remember { mutableStateOf("") }
    var showConfirmStep by remember { mutableStateOf(false) }
    var phoneInput by remember(state.emergencyPhone) { mutableStateOf(state.emergencyPhone) }
    val timeFmt = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.forLanguageTag("id-ID")) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Bantuan Keluarga (SOS)",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.error
        )

        // Prominent Safety Disclaimer (preserved from 0.9 staging spec)
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Kandidat QA 0.9. Bukan layanan darurat medis atau polisi (112/119). Jika membutuhkan pertolongan sekarang, gunakan tombol Buka Telepon di bawah untuk menelepon langsung.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(14.dp)
            )
        }

        // Parent / Both mode 2-Step SOS Trigger
        if (state.mode != "child") {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (childRelations.isEmpty()) {
                        Text(
                            text = "Hubungkan Anak di tab Keluarga terlebih dahulu untuk mengirim permintaan bantuan SOS ke keluarga.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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

                        OutlinedTextField(
                            value = sosNote,
                            onValueChange = { if (it.length <= 200) sosNote = it },
                            label = { Text("Catatan singkat (opsional)") },
                            placeholder = { Text("Contoh: Mohon segera telepon Ibu/Bapak") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sos_note_input")
                        )
                    }

                    Button(
                        onClick = { showConfirmStep = true },
                        enabled = childRelations.isNotEmpty() && primaryChildUid.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .testTag("sos_open_button")
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "SOS — BUTUH BANTUAN",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Step 2 Confirmation prevents accidental senior tap
                    AnimatedVisibility(visible = showConfirmStep) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Apakah Anda yakin ingin meminta bantuan keluarga sekarang?",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = {
                                            onSendConfirmedSos(primaryChildUid, backupChildUid, sosNote)
                                            sosNote = ""
                                            showConfirmStep = false
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        ),
                                        modifier = Modifier
                                            .weight(1.3f)
                                            .height(52.dp)
                                            .testTag("sos_confirm_send_button")
                                    ) {
                                        Text("YA, MINTA BANTUAN", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { showConfirmStep = false },
                                        modifier = Modifier
                                            .weight(0.9f)
                                            .height(52.dp)
                                            .testTag("sos_abort_button")
                                    ) {
                                        Text("Batal")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Direct Phone Dialer (Zero-permission ACTION_DIAL, Play Policy compliant)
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
                Text("Telepon Langsung Keluarga", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { raw ->
                        val sanitized = raw.filter { it.isDigit() || it in "+- " }.take(21)
                        phoneInput = sanitized
                    },
                    label = { Text("Nomor telepon keluarga (masukkan jika perlu)") },
                    placeholder = { Text("Nomor yang Anda kenal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("sos_phone_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            val cleanNumber = PhoneSanitizer.sanitizeDialNumber(phoneInput)
                            if (cleanNumber == null) {
                                Toast.makeText(context, "Masukkan nomor telepon yang valid terlebih dahulu.", Toast.LENGTH_SHORT).show()
                            } else {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanNumber"))
                                try {
                                    context.startActivity(dialIntent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Aplikasi telepon tidak tersedia di perangkat ini.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("sos_dial_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Buka Telepon")
                    }
                    OutlinedButton(
                        onClick = onRefreshSos,
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("sos_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Perbarui status SOS", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // SOS History & Handling
        Text("Riwayat Permintaan Bantuan (SOS)", style = MaterialTheme.typography.titleMedium)
        if (state.sosEvents.isEmpty()) {
            Text(
                text = "Tidak ada permintaan SOS aktif saat ini.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.sosEvents.forEach { sos ->
                    val statusLabel = when (sos.status) {
                        "active" -> "AKTIF — BUTUH RESPON"
                        "acknowledged" -> "SEDANG DITANGANI (${sos.handledByName})"
                        else -> "SELESAI (${sos.handledByName})"
                    }
                    Surface(
                        color = if (sos.status == "active") {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(sos.parentName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = if (sos.synced) statusLabel else "Antrean Offline",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (sos.status == "active") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(sos.note, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = timeFmt.format(Date(sos.createdAtMillis)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (sos.status != "resolved" && sos.synced) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (sos.status == "active") {
                                        OutlinedButton(
                                            onClick = { onResolveSos(sos.eventId, "acknowledged") },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("Saya Tangani")
                                        }
                                    }
                                    Button(
                                        onClick = { onResolveSos(sos.eventId, "resolved") },
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Text("Tandai Selesai")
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
