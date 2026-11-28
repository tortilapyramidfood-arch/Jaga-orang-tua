package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.platform.OemBatteryHelper
import com.example.security.PhoneSanitizer
import com.example.viewmodel.MainUiState

@Composable
fun AccountSystemTab(
    state: MainUiState,
    onSaveProfile: (nickname: String, mode: String, emergencyPhone: String) -> Unit,
    onSignOut: () -> Unit,
    onRunReliabilityCheck: () -> Unit,
    onGenerateEncryptedBackup: () -> Unit,
    onRestoreEncryptedBackup: (cipherText: String) -> Unit,
    onEraseAccount: (confirmPhrase: String) -> Unit,
    onWidgetPreviewCheckIn: (asParent: Boolean) -> Unit,
    onToggleLargeText: (Boolean) -> Unit,
    onToggleVoiceFeedback: (Boolean) -> Unit,
    onTestVoiceFeedback: () -> Unit
) {
    val context = LocalContext.current
    var nickname by remember(state.nickname) { mutableStateOf(state.nickname) }
    var mode by remember(state.mode) { mutableStateOf(state.mode) }
    var emergencyPhone by remember(state.emergencyPhone) { mutableStateOf(state.emergencyPhone) }
    var restoreInput by remember { mutableStateOf("") }
    var eraseConfirm by remember { mutableStateOf("") }
    var previewAsParent by remember(state.mode) { mutableStateOf(state.mode != "child") }
    var showPrivacyPolicy by remember { mutableStateOf(false) }

    if (showPrivacyPolicy) {
        PrivacyPolicyDialog(onDismiss = { showPrivacyPolicy = false })
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Akun, Widget & Privasi", style = MaterialTheme.typography.headlineSmall)

        // Profile Form (#account)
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
                    text = "Akun Google: ${state.email.ifBlank { "Terverifikasi" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = nickname,
                    onValueChange = { if (it.length <= 80) nickname = it },
                    label = { Text("Nama panggilan") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_nickname_input")
                )

                Text("Tampilan saya:", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("parent" to "Orang Tua", "child" to "Anak", "both" to "Keduanya").forEach { (key, label) ->
                        FilterChip(
                            selected = mode == key,
                            onClick = { mode = key },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = emergencyPhone,
                    onValueChange = { raw -> emergencyPhone = raw.filter { it.isDigit() || it in "+- " }.take(21) },
                    label = { Text("Nomor telepon keluarga (opsional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_phone_input")
                )

                // Account code readonly + Copy
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kode akun saya (bagikan hanya ke keluarga)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = state.accountCode,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Kode Akun", state.accountCode))
                                Toast.makeText(context, "Kode akun disalin.", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("copy_account_code_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Salin kode akun", modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Salin")
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSaveProfile(nickname, mode, emergencyPhone) },
                        enabled = !state.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                            .testTag("profile_save_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Simpan Profil")
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(50.dp)
                            .testTag("sign_out_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Keluar")
                    }
                }
            }
        }

        // Aksesibilitas Lansia (Mode Huruf Ekstra Besar + Konfirmasi Suara Offline TTS)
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
                    Icon(Icons.Filled.AccessibilityNew, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Aksesibilitas Lansia", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Dirancang khusus agar mudah dibaca dan memberi konfirmasi suara Bahasa Indonesia secara offline tanpa internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Mode Huruf Ekstra Besar", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Memperbesar seluruh teks di aplikasi untuk kenyamanan mata orang tua.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.largeTextEnabled,
                        onCheckedChange = onToggleLargeText,
                        modifier = Modifier.testTag("toggle_large_text_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Konfirmasi Suara (Offline TTS)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Membacakan konfirmasi lembut saat kabar sehat, makan, obat, atau SOS dikirim.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.voiceFeedbackEnabled,
                        onCheckedChange = onToggleVoiceFeedback,
                        modifier = Modifier.testTag("toggle_voice_feedback_switch")
                    )
                }

                OutlinedButton(
                    onClick = onTestVoiceFeedback,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("test_voice_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Uji Suara Bahasa Indonesia")
                }
            }
        }

        // Live Native Smart Widget Preview (Connected to real account identity, NOT disconnected demo!)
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
                    Icon(Icons.Filled.Widgets, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Pratinjau Native Smart Widget (Live)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Terhubung langsung ke identitas akun Anda dan Room Database. Tekan lama layar utama Android → Widget → Jaga Orang Tua untuk memasang.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = previewAsParent,
                        onClick = { previewAsParent = true },
                        label = { Text("Tampilan Orang Tua") }
                    )
                    FilterChip(
                        selected = !previewAsParent,
                        onClick = { previewAsParent = false },
                        label = { Text("Tampilan Anak") }
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "♡ JAGA ORANG TUA",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (state.outboxEvents.isEmpty()) "Tersinkron" else "Antrean: ${state.outboxEvents.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${state.nickname} • ${if (previewAsParent) "Orang Tua" else "Mode Anak"}",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = state.familyUpdates.firstOrNull()?.message
                                ?: if (previewAsParent) {
                                    "Belum ada kabar hari ini. Sentuh tombol hijau untuk mengabari keluarga."
                                } else {
                                    "Pantau kabar orang tua & kirim sapaan hangat dengan 1 sentuhan."
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onWidgetPreviewCheckIn(previewAsParent) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(48.dp)
                                    .testTag("widget_preview_checkin_button")
                            ) {
                                Text(if (previewAsParent) "♡ SAYA BAIK" else "♡ SAPA ORANG TUA")
                            }
                            if (!previewAsParent) {
                                OutlinedButton(
                                    onClick = {
                                        val cleanPhone = PhoneSanitizer.sanitizeDialNumber(state.emergencyPhone)
                                        if (cleanPhone != null) {
                                            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanPhone"))
                                            runCatching { context.startActivity(dialIntent) }
                                        } else {
                                            Toast.makeText(
                                                context,
                                                "Isi nomor telepon keluarga yang valid di Profil untuk mengaktifkan pintasan Telepon.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("widget_preview_child_call_button")
                                ) {
                                    Icon(Icons.Filled.Call, contentDescription = "Telepon orang tua", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Telepon")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Android Keystore AES-256-GCM Encrypted Backup & Restore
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
                    Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Cadangan & Pemulihan Terenkripsi", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Dienkripsi dengan Android Keystore AES-256-GCM. Kunci tidak pernah meninggalkan perangkat.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onGenerateEncryptedBackup,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_backup_button")
                ) {
                    Text("Buat Cadangan Terenkripsi (Keystore)")
                }
                if (state.encryptedBackupSnippet.isNotBlank()) {
                    Text(
                        text = state.encryptedBackupSnippet.take(96) + "...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                            .padding(10.dp)
                    )
                    OutlinedButton(
                        onClick = {
                            restoreInput = state.encryptedBackupSnippet
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Cadangan Terenkripsi", state.encryptedBackupSnippet))
                            Toast.makeText(context, "Teks cadangan terenkripsi disalin.", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("Salin & Siapkan Uji Pemulihan")
                    }
                }
                OutlinedTextField(
                    value = restoreInput,
                    onValueChange = { restoreInput = it },
                    label = { Text("Tempel teks cadangan terenkripsi untuk pulihkan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { onRestoreEncryptedBackup(restoreInput) },
                    enabled = restoreInput.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("restore_backup_button")
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Verifikasi & Pulihkan Cadangan")
                }
            }
        }

        // Privasi, Keandalan & Hapus Akun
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
                    Text("Privasi dan Keandalan", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = onRunReliabilityCheck,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("reliability_check_button")
                ) {
                    Text("Periksa Sistem")
                }

                OutlinedButton(
                    onClick = { showPrivacyPolicy = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("account_privacy_policy_button")
                ) {
                    Icon(Icons.Filled.Policy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Kebijakan Privasi & Penafian Layanan")
                }
                state.reliabilityReport?.let { report ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = report.summaryText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Asisten & Pemeriksa Optimasi Baterai OEM (Play-Policy compliant)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BatteryChargingFull,
                                contentDescription = "Asisten baterai OEM",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Asisten Baterai • ${state.oemGuide.brandLabel}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = if (state.batteryUnrestricted) {
                                        "Status: Tidak dibatasi ✓ (Alarm & Widget optimal)"
                                    } else {
                                        "Status: Perlu diatur agar alarm 07.00, obat & 20.00 tidak tertunda"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.batteryUnrestricted) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    }
                                )
                            }
                        }

                        state.oemGuide.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val opened = OemBatteryHelper.openBatterySettings(context)
                                if (!opened) {
                                    Toast.makeText(
                                        context,
                                        "Buka Pengaturan → Aplikasi → Jaga Orang Tua → Baterai secara manual.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("open_oem_battery_settings_button")
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Buka Pengaturan Baterai")
                        }
                    }
                }

                Text(
                    text = "Penghapusan akun memutus hubungan keluarga, menghapus riwayat terkait di server & lokal, dan mencabut sesi. Demi keamanan, masuk kembali dengan Google sebelum menghapus akun (maksimal 5 menit sejak login).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = eraseConfirm,
                    onValueChange = { if (it.length <= 20) eraseConfirm = it },
                    label = { Text("Ketik HAPUS AKUN untuk mengonfirmasi") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("erase_confirm_input")
                )
                OutlinedButton(
                    onClick = { onEraseAccount(eraseConfirm) },
                    enabled = eraseConfirm.trim() == "HAPUS AKUN" && !state.isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("erase_account_button")
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hapus Akun dan Data")
                }
            }
        }
    }
}
