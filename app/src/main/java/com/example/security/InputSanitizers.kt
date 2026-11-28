package com.example.security

data class ValidatedBackupPayload(
    val nickname: String,
    val mode: String,
    val emergencyPhone: String,
    val morningEveningEnabled: Boolean,
    val mealReminderEnabled: Boolean,
    val medicationTime: String
)

/**
 * Strict allowlist validator for external BROWSABLE deep links (QR & App Links).
 */
object DeepLinkValidator {
    private val INVITE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{6,64}$")

    fun extractValidInviteId(
        scheme: String?,
        host: String?,
        pathSegments: List<String>?
    ): String? {
        val normalizedScheme = scheme?.lowercase() ?: return null
        val normalizedHost = host?.lowercase() ?: return null
        val segments = pathSegments ?: emptyList()

        val candidate = when (normalizedScheme) {
            "jagaorangtua" -> {
                if (normalizedHost != "invite" || segments.size != 1) return null
                segments.first()
            }
            "https" -> {
                if (normalizedHost != "jagaorangtua.app") return null
                if (segments.size != 2 || segments[0] != "invite") return null
                segments[1]
            }
            else -> return null
        }

        return candidate.takeIf { INVITE_ID_REGEX.matches(it) }
    }
}

/**
 * Sanitizes telephone numbers before building Android tel: dial intents.
 * Blocks USSD/MMI control codes (*, #, ;, ,, %) and malformed inputs.
 */
object PhoneSanitizer {
    private val STRICT_DIAL_REGEX = Regex("^\\+?[0-9]{3,18}$")

    fun sanitizeDialNumber(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        // Reject any USSD/MMI or URI-control characters explicitly
        if (trimmed.any { it == '*' || it == '#' || it == ';' || it == ',' || it == '%' }) {
            return null
        }
        val hasLeadingPlus = trimmed.startsWith("+")
        val digitsOnly = trimmed.filter { it.isDigit() }
        val normalized = if (hasLeadingPlus) "+$digitsOnly" else digitsOnly
        return normalized.takeIf { STRICT_DIAL_REGEX.matches(it) }
    }
}

/**
 * Validates decrypted Keystore backup JSON payloads before restoring into profile & reminders.
 * Uses a self-contained pure-Kotlin JSON flat-object parser so validation behaves identically
 * on both Android devices and JVM unit tests.
 */
object BackupPayloadValidator {
    private val VALID_MODES = setOf("parent", "child", "both")
    private val MED_TIME_REGEX = Regex("^([01][0-9]|2[0-3]):[0-5][0-9]$")

    fun parseAndValidate(jsonText: String): Result<ValidatedBackupPayload> {
        return runCatching {
            val map = parseFlatJsonObject(jsonText)
            val version = (map["version"] as? String)?.trim().orEmpty()
            require(version.isNotEmpty() && version.length <= 24) {
                "Format versi cadangan tidak dikenali."
            }
            val nickname = (map["nickname"] as? String)?.trim()?.take(80).orEmpty()
            require(nickname.isNotEmpty()) {
                "Nama panggilan di dalam cadangan tidak valid."
            }
            val mode = (map["mode"] as? String)?.trim().orEmpty()
            require(mode in VALID_MODES) {
                "Mode tampilan di dalam cadangan tidak valid."
            }
            val rawPhone = (map["emergencyPhone"] as? String)?.trim().orEmpty()
            val sanitizedPhone = if (rawPhone.isEmpty()) {
                ""
            } else {
                PhoneSanitizer.sanitizeDialNumber(rawPhone)
                    ?: throw IllegalArgumentException("Nomor telepon darurat di dalam cadangan tidak valid.")
            }
            val medTime = (map["medicationTime"] as? String)?.trim().orEmpty()
            require(medTime.isEmpty() || MED_TIME_REGEX.matches(medTime)) {
                "Format waktu obat di dalam cadangan tidak valid."
            }
            ValidatedBackupPayload(
                nickname = nickname,
                mode = mode,
                emergencyPhone = sanitizedPhone,
                morningEveningEnabled = (map["morningEveningEnabled"] as? Boolean) ?: true,
                mealReminderEnabled = (map["mealReminderEnabled"] as? Boolean) ?: false,
                medicationTime = medTime
            )
        }
    }

    private fun parseFlatJsonObject(raw: String): Map<String, Any> {
        val text = raw.trim()
        require(text.startsWith("{") && text.endsWith("}")) { "JSON cadangan tidak valid." }
        val result = mutableMapOf<String, Any>()
        var i = 1
        val end = text.length - 1

        fun skipWhitespace() {
            while (i < end && text[i].isWhitespace()) i++
        }

        fun readQuotedString(): String {
            require(i < end && text[i] == '"') { "Expected quote at $i" }
            i++
            val sb = StringBuilder()
            while (i < end) {
                val c = text[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(i < end) { "Unterminated escape" }
                        when (val esc = text[i++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        skipWhitespace()
        while (i < end) {
            val key = readQuotedString()
            skipWhitespace()
            require(i < end && text[i] == ':') { "Expected ':' after key $key" }
            i++
            skipWhitespace()
            require(i < end) { "Expected value for $key" }
            val value: Any = when (text[i]) {
                '"' -> readQuotedString()
                't' -> {
                    require(text.startsWith("true", i)) { "Invalid boolean" }
                    i += 4
                    true
                }
                'f' -> {
                    require(text.startsWith("false", i)) { "Invalid boolean" }
                    i += 5
                    false
                }
                'n' -> {
                    require(text.startsWith("null", i)) { "Invalid null" }
                    i += 4
                    ""
                }
                else -> {
                    val startNum = i
                    while (i < end && (text[i].isDigit() || text[i] in "-+.eE")) i++
                    val numStr = text.substring(startNum, i)
                    require(numStr.isNotEmpty()) { "Invalid token at $startNum" }
                    numStr.toLongOrNull() ?: numStr.toDouble()
                }
            }
            result[key] = value
            skipWhitespace()
            if (i < end) {
                require(text[i] == ',') { "Expected ',' at $i" }
                i++
                skipWhitespace()
            }
        }
        return result
    }
}
