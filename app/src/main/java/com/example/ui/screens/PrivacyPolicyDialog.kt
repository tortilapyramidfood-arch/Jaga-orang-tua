package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * In-app Kebijakan Privasi & Penafian Layanan (accessible before and after sign-in)
 * designed for senior readability and Google Play policy transparency.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyDialog(
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = { Text("Kebijakan Privasi & Penafian") },
                    navigationIcon = {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("privacy_policy_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Kembali"
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column {
                                Text(
                                    text = "Jaga Orang Tua — Versi 0.9.0-qa",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Prinsip kami: Widget First · Offline First · Family First · Tanpa Pelacakan Lokasi.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    PolicySectionCard(
                        title = "1. Tanpa Pelacakan Lokasi (Zero Location Tracking)",
                        body = "Jaga Orang Tua TIDAK meminta izin GPS, TIDAK melacak posisi orang tua di latar belakang, dan TIDAK menyimpan riwayat lokasi. Fitur Perhatian Keluarga (Guardian) bekerja murni berdasarkan persetujuan orang tua dan konfirmasi kabar pagi 07.00 / malam 20.00."
                    )

                    PolicySectionCard(
                        title = "2. Data yang Dikumpulkan & Tujuan Penggunaan",
                        body = "• Identitas Akun Google (UID, nama tampilan, email): hanya untuk autentikasi aman dan memisahkan data antar-keluarga.\n" +
                            "• Profil & Relasi Keluarga (nama panggilan, mode tampilan, nomor telepon opsional, kode akun): untuk menghubungkan orang tua dan anak atas persetujuan bersama.\n" +
                            "• Kabar Harian, Pengingat, Guardian & SOS: disimpan di database lokal (Room) agar tetap berfungsi offline dan disinkronkan secara terenkripsi melalui HTTPS ke Cloud Firestore hanya untuk anggota keluarga yang terhubung.\n" +
                            "• Token Notifikasi Perangkat (FCM): disimpan khusus untuk perangkat milik akun Anda agar pengingat darurat dan kabar keluarga dapat dikirim secara langsung, dan otomatis dihapus saat Anda keluar atau menghapus akun.\n" +
                            "• Kamera (opsional): hanya digunakan saat Anda memilih memindai QR undangan keluarga secara offline di perangkat; tidak ada foto atau video yang disimpan maupun diunggah ke server."
                    )

                    PolicySectionCard(
                        title = "3. Keamanan & Enkripsi",
                        body = "Seluruh komunikasi jaringan dilindungi enkripsi TLS/HTTPS. Cadangan lokal dienkripsi menggunakan Android Keystore AES-256-GCM yang kuncinya tidak pernah meninggalkan perangkat Anda. Aturan akses server (Firestore Security Rules) mencegah akun asing membaca atau menulis data keluarga Anda."
                    )

                    PolicySectionCard(
                        title = "4. Kontrol Penuh & Penghapusan Akun",
                        body = "Anda berhak memutus hubungan keluarga kapan saja melalui tab Keluarga. Anda juga dapat menghapus akun dan seluruh data terkait (profil, relasi, undangan, riwayat kabar, pengingat, Guardian, SOS, token notifikasi, serta database lokal) secara permanen melalui menu Hapus Akun dan Data di tab Akun."
                    )

                    PolicySectionCard(
                        title = "5. Penafian Layanan Non-Darurat",
                        body = "Jaga Orang Tua adalah alat bantu komunikasi dan perhatian keluarga, BUKAN layanan darurat medis, ambulans, atau kepolisian resmi (112/119). Keterlambatan jaringan, mode hemat baterai perangkat, atau perangkat mati dapat memengaruhi pengiriman pemberitahuan. Untuk kondisi gawat darurat, segera gunakan tombol Buka Telepon atau hubungi layanan darurat setempat."
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("privacy_policy_close_button")
                    ) {
                        Text("Saya Mengerti & Tutup")
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PolicySectionCard(
    title: String,
    body: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
