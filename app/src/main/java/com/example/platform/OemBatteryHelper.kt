package com.example.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class OemBatteryGuide(
    val brandLabel: String,
    val steps: List<String>
)

/**
 * Play-Policy-compliant OEM battery optimization diagnostic and guidance helper
 * for Samsung, Xiaomi/Redmi/POCO, OPPO, Vivo, and Realme devices.
 * Uses zero restricted permissions (opens standard system settings only).
 */
object OemBatteryHelper {

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun currentDeviceGuide(): OemBatteryGuide {
        return guideForManufacturer(Build.MANUFACTURER ?: "")
    }

    fun guideForManufacturer(manufacturerRaw: String): OemBatteryGuide {
        val m = manufacturerRaw.trim().lowercase()
        return when {
            m.contains("samsung") -> OemBatteryGuide(
                brandLabel = "Samsung (One UI)",
                steps = listOf(
                    "Buka Pengaturan → Aplikasi → Jaga Orang Tua → Baterai.",
                    "Pilih 'Tidak dibatasi' (Unrestricted).",
                    "Pastikan aplikasi tidak masuk daftar 'Aplikasi tidur lelap' di Perawatan Perangkat."
                )
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> OemBatteryGuide(
                brandLabel = "Xiaomi / Redmi / POCO (MIUI/HyperOS)",
                steps = listOf(
                    "Buka Info Aplikasi Jaga Orang Tua → aktifkan 'Mulai otomatis' (Autostart).",
                    "Pilih Penghemat baterai → ubah ke 'Tidak ada pembatasan'.",
                    "Kunci aplikasi di layar Recent Apps agar widget dan alarm tetap aktif."
                )
            )
            m.contains("oppo") -> OemBatteryGuide(
                brandLabel = "OPPO (ColorOS)",
                steps = listOf(
                    "Buka Pengaturan → Manajemen Aplikasi → Jaga Orang Tua → Penggunaan Baterai.",
                    "Aktifkan 'Izinkan aktivitas latar belakang' dan 'Izinkan mulai otomatis'.",
                    "Matikan optimalisasi tidur siaga untuk Jaga Orang Tua."
                )
            )
            m.contains("vivo") || m.contains("iqoo") -> OemBatteryGuide(
                brandLabel = "Vivo (Funtouch OS)",
                steps = listOf(
                    "Buka Pengaturan → Baterai → Konsumsi daya latar belakang tinggi.",
                    "Aktifkan izin untuk Jaga Orang Tua agar alarm pengingat tidak tertunda.",
                    "Buka iManager → Pengelola Aplikasi → aktifkan Mulai Otomatis."
                )
            )
            m.contains("realme") -> OemBatteryGuide(
                brandLabel = "Realme (Realme UI)",
                steps = listOf(
                    "Buka Info Aplikasi Jaga Orang Tua → Penggunaan Baterai.",
                    "Aktifkan 'Izinkan aktivitas latar belakang' dan 'Izinkan mulai otomatis'.",
                    "Nonaktifkan pembatasan latar belakang di menu Baterai."
                )
            )
            else -> OemBatteryGuide(
                brandLabel = "Android (${manufacturerRaw.ifBlank { "Standar" }})",
                steps = listOf(
                    "Buka Pengaturan → Aplikasi → Jaga Orang Tua → Baterai.",
                    "Pilih 'Tidak dibatasi' (Unrestricted) agar alarm 07.00, obat & 20.00 tepat waktu.",
                    "Pastikan izin notifikasi dalam keadaan aktif."
                )
            )
        }
    }

    /**
     * Opens standard Android Battery Optimization settings list (zero special permissions required).
     */
    fun openBatterySettings(context: Context): Boolean {
        val batteryListIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(batteryListIntent)
            true
        } catch (_: Exception) {
            try {
                val appDetails = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(appDetails)
                true
            } catch (_: Exception) {
                false
            }
        }
    }
}
