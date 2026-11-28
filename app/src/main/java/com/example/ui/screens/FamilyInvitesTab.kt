package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.remote.FamilyInviteDoc
import com.example.security.ParsedQrPayload
import com.example.security.QrCodeGenerator
import com.example.viewmodel.MainUiState

@Composable
fun FamilyInvitesTab(
    state: MainUiState,
    onCreateInvite: (inviterRole: String, recipientCode: String) -> Unit,
    onRespondInvite: (invite: FamilyInviteDoc, accept: Boolean) -> Unit,
    onCancelInvite: (inviteId: String) -> Unit,
    onSeverRelation: (relationId: String) -> Unit,
    onQrInviteScanned: (inviteId: String) -> Unit
) {
    val context = LocalContext.current
    var inviterRole by remember { mutableStateOf(if (state.mode == "parent") "parent" else "child") }
    var recipientCode by remember { mutableStateOf("") }
    var showQrScanner by remember { mutableStateOf(false) }

    if (showQrScanner) {
        QrScannerDialog(
            onQrDecoded = { payload ->
                showQrScanner = false
                when (payload) {
                    is ParsedQrPayload.AccountCode -> {
                        recipientCode = payload.code
                        Toast.makeText(context, "Kode akun ${payload.code} terbaca dari QR.", Toast.LENGTH_SHORT).show()
                    }
                    is ParsedQrPayload.InviteLink -> {
                        onQrInviteScanned(payload.inviteId)
                        Toast.makeText(context, "Undangan keluarga terbaca! Silakan setujui di daftar undangan masuk.", Toast.LENGTH_LONG).show()
                    }
                }
            },
            onDismiss = { showQrScanner = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Keluarga Saya",
            style = MaterialTheme.typography.headlineSmall
        )

        // 3-Step Guide (preserved from 0.9 staging spec)
        if (state.relations.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "1. Simpan profil di tab Akun.\n2. Salin atau minta kode akun keluarga.\n3. Buat undangan dan minta keluarga menyetujui.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        // Share My Account Code Card
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kode Akun Saya (bagikan hanya ke keluarga)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = state.accountCode.ifBlank { "Menyiapkan..." },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = { copyToClipboard(context, "Kode Akun", state.accountCode) },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("copy_account_code_family_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Salin kode akun", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Salin")
                }
            }
        }

        // Pending Incoming Invites (#pending)
        if (state.pendingIncomingInvites.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Undangan Keluarga Masuk (${state.pendingIncomingInvites.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "Setujui hanya jika Anda mengenal pengundang. Hubungan dapat diputus kapan saja.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    state.pendingIncomingInvites.forEach { invite ->
                        val roleText = if (invite.inviterRole == "parent") "Orang Tua" else "Anak"
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${invite.inviterName} mengundang Anda sebagai ${if (invite.inviterRole == "parent") "Anak" else "Orang Tua"} (Pengundang: $roleText)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { onRespondInvite(invite, true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("accept_invite_button")
                                    ) {
                                        Text("Setujui Hubungan")
                                    }
                                    OutlinedButton(
                                        onClick = { onRespondInvite(invite, false) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("decline_invite_button")
                                    ) {
                                        Text("Tolak / Abaikan")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active Family Relations (#relations)
        Text(
            text = "Relasi Keluarga Aktif (${state.relations.size})",
            style = MaterialTheme.typography.titleMedium
        )
        if (state.relations.isEmpty()) {
            Text(
                text = "Belum ada anggota keluarga terhubung.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.relations.forEach { rel ->
                    val otherName = if (rel.parentUid == state.userId) rel.childName else rel.parentName
                    val otherRole = if (rel.parentUid == state.userId) "Anak" else "Orang Tua"
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Person,
                                    contentDescription = otherName,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(otherName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Peran: $otherRole • Terhubung",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { onSeverRelation(rel.relationId) },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("sever_relation_${rel.relationId}")
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = "Putus hubungan", modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Putus")
                            }
                        }
                    }
                }
            }
        }

        // Create New Invite + QR & App Link Card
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Undang Keluarga (QR & App Link)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                Text(
                    text = "Saya dalam hubungan ini:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = inviterRole == "child",
                        onClick = { inviterRole = "child" },
                        label = { Text("Anak") }
                    )
                    FilterChip(
                        selected = inviterRole == "parent",
                        onClick = { inviterRole = "parent" },
                        label = { Text("Orang Tua") }
                    )
                }

                OutlinedTextField(
                    value = recipientCode,
                    onValueChange = { if (it.length <= 43) recipientCode = it.uppercase() },
                    label = { Text("Kode akun penerima (dari HP keluarga)") },
                    placeholder = { Text("JOT-XXXX-XXXX") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recipient_code_input")
                )

                OutlinedButton(
                    onClick = { showQrScanner = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_qr_scanner_button")
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Pindai QR Undangan / Kode Akun")
                }

                Button(
                    onClick = {
                        onCreateInvite(inviterRole, recipientCode)
                    },
                    enabled = recipientCode.trim().length >= 6 && !state.isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("invite_create_button")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Buat Undangan")
                }

                // Generated Share Link + Offline QR Code Bitmap
                val activeShareInvite = state.lastCreatedInvite
                    ?: state.outgoingInvites.firstOrNull { it.status == "pending" }
                if (activeShareInvite != null) {
                    val shareUrl = "https://jagaorangtua.app/invite/${activeShareInvite.id}"
                    val qrBitmap = remember(shareUrl) {
                        QrCodeGenerator.generateInviteQrBitmap(shareUrl, 440)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Bagikan hanya kepada anggota keluarga yang dituju. Link sekali pakai, berlaku 24 jam.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (qrBitmap != null) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "QR undangan keluarga",
                                    modifier = Modifier
                                        .size(200.dp)
                                        .border(
                                            2.dp,
                                            MaterialTheme.colorScheme.primary,
                                            RoundedCornerShape(14.dp)
                                        )
                                )
                            }
                            Text(
                                text = shareUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { copyToClipboard(context, "Link Undangan", shareUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("copy_invite_link_button")
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Salin Link")
                                }
                                OutlinedButton(
                                    onClick = { onCancelInvite(activeShareInvite.id) },
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("cancel_invite_button")
                                ) {
                                    Text("Batalkan")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label disalin.", Toast.LENGTH_SHORT).show()
}
