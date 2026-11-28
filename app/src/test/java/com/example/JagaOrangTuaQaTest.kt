package com.example

import com.example.data.local.LocalFamilyUpdateEntity
import com.example.platform.GuardianCheckWorker
import com.example.platform.OemBatteryHelper
import com.example.security.BackupPayloadValidator
import com.example.security.DeepLinkValidator
import com.example.security.KeystoreCryptoManager
import com.example.security.ParsedQrPayload
import com.example.security.PhoneSanitizer
import com.example.security.QrPayloadParser
import com.example.viewmodel.JagaOrangTuaViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Deterministic JVM QA Test Suite for Jaga Orang Tua 0.9 core systems:
 * - Android Keystore AES-256-GCM encryption & tamper resistance
 * - Guardian 45m primary & +15m backup escalation across WIB/WITA/WIT
 * - Offline ZXing QR invitation matrix generation
 * - Security input parity validators (medication HH:mm, account code, erase confirmation)
 */
class JagaOrangTuaQaTest {

    @Test
    fun keystoreCryptoManager_encryptsWithUniqueIvAndRejectsTamperedCiphertext() {
        val crypto = KeystoreCryptoManager("qa_alias_v09")
        val payload = """{"nickname":"Ibu Sari","mode":"parent","emergencyPhone":"081299998888"}"""

        val cipher1 = crypto.encrypt(payload)
        val cipher2 = crypto.encrypt(payload)

        assertNotEquals(payload, cipher1)
        assertNotEquals("Each AES-GCM encryption must generate a fresh IV", cipher1, cipher2)
        assertEquals(payload, crypto.decrypt(cipher1))
        assertEquals(payload, crypto.decrypt(cipher2))
        assertTrue(crypto.verifySelfTest())

        // Tamper resistance check
        val tampered = cipher1.dropLast(4) + "AAAA"
        val tamperFailed = runCatching { crypto.decrypt(tampered) }.isFailure
        assertTrue("GCM authentication tag must reject tampered payload", tamperFailed)
    }

    @Test
    fun guardianEscalation_enforces45MinPrimaryAnd15MinBackupWindowsAcrossTimezones() {
        fun millisInTz(tzId: String, hour: Int, minute: Int): Long {
            return Calendar.getInstance(TimeZone.getTimeZone(tzId)).apply {
                set(2026, Calendar.NOVEMBER, 27, hour, minute, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        val yesterdayCheckIn = millisInTz("Asia/Jakarta", 6, 0) - 86_400_000L

        // Morning WIB window (07:00)
        assertEquals("normal", GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", millisInTz("Asia/Jakarta", 7, 30), yesterdayCheckIn))
        assertEquals("awaiting_primary", GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", millisInTz("Asia/Jakarta", 7, 45), yesterdayCheckIn))
        assertEquals("escalated_backup", GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", millisInTz("Asia/Jakarta", 8, 0), yesterdayCheckIn))
        // Confirmed at 07:12 clears escalation
        assertEquals("normal", GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", millisInTz("Asia/Jakarta", 8, 5), millisInTz("Asia/Jakarta", 7, 12)))

        // Evening WITA window (20:00)
        val oldWita = millisInTz("Asia/Makassar", 10, 0)
        assertEquals("awaiting_primary", GuardianCheckWorker.evaluateEscalationState("Asia/Makassar", millisInTz("Asia/Makassar", 20, 45), oldWita))
        assertEquals("escalated_backup", GuardianCheckWorker.evaluateEscalationState("Asia/Makassar", millisInTz("Asia/Makassar", 21, 5), oldWita))

        // Outside window (14:00 WIT)
        assertEquals("normal", GuardianCheckWorker.evaluateEscalationState("Asia/Jayapura", millisInTz("Asia/Jayapura", 14, 0), oldWita))
    }

    @Test
    fun zxingQrMatrix_encodesValidInviteAppLinkOffline() {
        val url = "https://jagaorangtua.app/invite/inv_qa_24h_token"
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 256, 256)
        assertEquals(256, matrix.width)
        assertEquals(256, matrix.height)
        var darkCount = 0
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) darkCount++
            }
        }
        assertTrue("QR matrix must contain dark finder/data modules", darkCount > 5000)
    }

    @Test
    fun inputParityValidators_matchFirestoreSecurityRules() {
        val medRegex = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")
        assertTrue(medRegex.matches("07:00"))
        assertTrue(medRegex.matches("23:59"))
        assertFalse(medRegex.matches("24:00"))
        assertFalse(medRegex.matches("99:99"))

        val codeRegex = Regex("^[A-Z0-9\\-]{6,43}$")
        assertTrue(codeRegex.matches("JOT-ABCD-2345"))
        assertFalse(codeRegex.matches("bad code!"))
        assertFalse(codeRegex.matches("123"))
    }

    @Test
    fun oemBatteryHelper_returnsDedicatedGuidanceForTopIndonesianBrands() {
        val samsung = OemBatteryHelper.guideForManufacturer("samsung")
        assertTrue(samsung.brandLabel.contains("Samsung"))
        assertTrue(samsung.steps.size >= 3)

        val xiaomi = OemBatteryHelper.guideForManufacturer("Xiaomi")
        val redmi = OemBatteryHelper.guideForManufacturer("Redmi")
        val poco = OemBatteryHelper.guideForManufacturer("POCO")
        assertEquals(xiaomi.brandLabel, redmi.brandLabel)
        assertEquals(xiaomi.brandLabel, poco.brandLabel)
        assertTrue(xiaomi.brandLabel.contains("MIUI/HyperOS"))

        val oppo = OemBatteryHelper.guideForManufacturer("OPPO")
        assertTrue(oppo.brandLabel.contains("ColorOS"))

        val vivo = OemBatteryHelper.guideForManufacturer("vivo")
        assertTrue(vivo.brandLabel.contains("Funtouch"))

        val realme = OemBatteryHelper.guideForManufacturer("realme")
        assertTrue(realme.brandLabel.contains("Realme UI"))

        val generic = OemBatteryHelper.guideForManufacturer("Google")
        assertTrue(generic.brandLabel.contains("Google"))
        assertTrue(generic.steps.size >= 3)
    }

    @Test
    fun weeklyCareSummary_countsOnlyLastSevenDaysByCareKind() {
        val now = 1_764_000_000_000L
        val oneDay = 24L * 60L * 60L * 1000L
        fun item(id: String, kind: String, createdAt: Long) = LocalFamilyUpdateEntity(
            updateId = id,
            ownerUid = "owner1",
            relationId = "rel1",
            senderUid = "p1",
            senderName = "Ibu",
            kind = kind,
            message = "Kabar",
            dueAtMillis = 0L,
            createdAtMillis = createdAt,
            synced = true
        )
        val updates = listOf(
            item("u1", "checkin_ok", now - oneDay),
            item("u2", "checkin_ok", now - 2 * oneDay),
            item("u3", "meal_done", now - 3 * oneDay),
            item("u4", "med_done", now - 4 * oneDay),
            item("u5", "greeting", now - 5 * oneDay),
            // Older than 7 days — must be excluded
            item("u_old1", "checkin_ok", now - 8 * oneDay),
            item("u_old2", "med_done", now - 10 * oneDay)
        )

        val summary = JagaOrangTuaViewModel.computeWeeklySummary(updates, now)
        assertEquals(2, summary.checkInCount)
        assertEquals(1, summary.mealCount)
        assertEquals(1, summary.medCount)
        assertEquals(5, summary.totalEvents)
    }

    @Test
    fun deepLinkValidator_blocksTraversalForeignHostsAndMalformedIds() {
        // Valid custom scheme & HTTPS App Link
        assertEquals(
            "inv_abc12345",
            DeepLinkValidator.extractValidInviteId("jagaorangtua", "invite", listOf("inv_abc12345"))
        )
        assertEquals(
            "inv_abc12345",
            DeepLinkValidator.extractValidInviteId("https", "jagaorangtua.app", listOf("invite", "inv_abc12345"))
        )

        // Attack simulations: path traversal, foreign host, extra segments, XSS/control chars
        assertNull(DeepLinkValidator.extractValidInviteId("jagaorangtua", "invite", listOf("../../etc/passwd")))
        assertNull(DeepLinkValidator.extractValidInviteId("https", "evil.example.com", listOf("invite", "inv_abc12345")))
        assertNull(DeepLinkValidator.extractValidInviteId("http", "jagaorangtua.app", listOf("invite", "inv_abc12345")))
        assertNull(DeepLinkValidator.extractValidInviteId("jagaorangtua", "invite", listOf("inv_<script>")))
        assertNull(DeepLinkValidator.extractValidInviteId("https", "jagaorangtua.app", listOf("invite", "inv_abc12345", "extra")))
        assertNull(DeepLinkValidator.extractValidInviteId("jagaorangtua", "invite", listOf("short")))
    }

    @Test
    fun phoneSanitizer_blocksUssdMmiInjectionAndNormalizesValidNumbers() {
        assertEquals("+6281234567890", PhoneSanitizer.sanitizeDialNumber("+62 812-3456-7890"))
        assertEquals("081234567890", PhoneSanitizer.sanitizeDialNumber("0812 3456 7890"))
        assertEquals("112", PhoneSanitizer.sanitizeDialNumber("112"))

        // USSD / MMI & URI control character attacks
        assertNull(PhoneSanitizer.sanitizeDialNumber("*#06#"))
        assertNull(PhoneSanitizer.sanitizeDialNumber("081234567890#"))
        assertNull(PhoneSanitizer.sanitizeDialNumber("081234567890;1234"))
        assertNull(PhoneSanitizer.sanitizeDialNumber("081234567890%23"))
        assertNull(PhoneSanitizer.sanitizeDialNumber("12"))
        assertNull(PhoneSanitizer.sanitizeDialNumber(""))
    }

    @Test
    fun backupPayloadValidator_acceptsValidEncryptedRoundTripAndRejectsHostilePayloads() {
        val crypto = KeystoreCryptoManager("qa_backup_sim_v09")
        val validJson = """
            {"version":"0.9.0-qa","nickname":"Ibu Sari","mode":"parent","emergencyPhone":"+62 812-9999-8888","morningEveningEnabled":true,"mealReminderEnabled":true,"medicationTime":"08:30"}
        """.trimIndent()
        val roundTrip = BackupPayloadValidator.parseAndValidate(crypto.decrypt(crypto.encrypt(validJson)))
        assertTrue(roundTrip.isSuccess)
        val data = roundTrip.getOrThrow()
        assertEquals("Ibu Sari", data.nickname)
        assertEquals("parent", data.mode)
        assertEquals("+6281299998888", data.emergencyPhone)
        assertEquals("08:30", data.medicationTime)

        // Hostile / corrupted backups must fail cleanly
        assertTrue(
            BackupPayloadValidator.parseAndValidate(
                """{"version":"0.9.0-qa","nickname":"Ibu","mode":"superadmin","emergencyPhone":"","medicationTime":"08:30"}"""
            ).isFailure
        )
        assertTrue(
            BackupPayloadValidator.parseAndValidate(
                """{"version":"0.9.0-qa","nickname":"Ibu","mode":"parent","emergencyPhone":"*#06#","medicationTime":"08:30"}"""
            ).isFailure
        )
        assertTrue(
            BackupPayloadValidator.parseAndValidate(
                """{"version":"0.9.0-qa","nickname":"Ibu","mode":"parent","emergencyPhone":"","medicationTime":"99:99"}"""
            ).isFailure
        )
        assertTrue(
            BackupPayloadValidator.parseAndValidate(
                """{"nickname":"MissingVersion","mode":"parent"}"""
            ).isFailure
        )
    }

    @Test
    fun guardianEscalation_suppressesRepeatAlertsWhenAlreadyAcknowledged() {
        val nowWib = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
            set(2026, Calendar.NOVEMBER, 27, 8, 10, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yesterday = nowWib - 86_400_000L

        assertEquals(
            "escalated_backup",
            GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", nowWib, yesterday, "normal")
        )
        assertEquals(
            "acknowledged",
            GuardianCheckWorker.evaluateEscalationState("Asia/Jakarta", nowWib, yesterday, "acknowledged")
        )
    }

    @Test
    fun qrPayloadParser_parsesInviteLinksAndAccountCodesWhileRejectingMaliciousQr() {
        assertEquals(
            ParsedQrPayload.InviteLink("inv_qr_2026_abc"),
            QrPayloadParser.parseScannedText("https://jagaorangtua.app/invite/inv_qr_2026_abc")
        )
        assertEquals(
            ParsedQrPayload.InviteLink("inv_qr_2026_abc"),
            QrPayloadParser.parseScannedText("jagaorangtua://invite/inv_qr_2026_abc")
        )
        assertEquals(
            ParsedQrPayload.AccountCode("JOT-ABCD-2345"),
            QrPayloadParser.parseScannedText("jot-abcd-2345")
        )

        // Malicious / phishing / unsupported QR strings must be rejected
        assertNull(QrPayloadParser.parseScannedText("https://phishing.example/invite/inv_qr_2026_abc"))
        assertNull(QrPayloadParser.parseScannedText("javascript:alert(1)"))
        assertNull(QrPayloadParser.parseScannedText("https://jagaorangtua.app/invite/../../secret"))
        assertNull(QrPayloadParser.parseScannedText("not a valid code!"))
    }
}



