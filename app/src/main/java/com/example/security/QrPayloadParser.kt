package com.example.security

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.net.URI

sealed class ParsedQrPayload {
    data class InviteLink(val inviteId: String) : ParsedQrPayload()
    data class AccountCode(val code: String) : ParsedQrPayload()
}

/**
 * Offline ZXing QR decoder and strict allowlist parser for Jaga Orang Tua invites & account codes.
 */
object QrPayloadParser {
    private val ACCOUNT_CODE_REGEX = Regex("^[A-Z0-9\\-]{6,43}$")

    private val qrHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true
    )

    /**
     * Pure-Kotlin deterministic parser supporting:
     * 1. Invite URLs: https://jagaorangtua.app/invite/<id> or jagaorangtua://invite/<id>
     * 2. Direct account codes: JOT-XXXX-XXXX
     */
    fun parseScannedText(rawText: String?): ParsedQrPayload? {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty() || text.length > 256) return null

        // Check if it looks like a URL / deep link first
        if (text.contains("://")) {
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            val segments = uri.path
                ?.split("/")
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            val inviteId = DeepLinkValidator.extractValidInviteId(
                scheme = uri.scheme,
                host = uri.host,
                pathSegments = segments
            )
            return inviteId?.let { ParsedQrPayload.InviteLink(it) }
        }

        // Otherwise check direct Account Code format
        val upper = text.uppercase()
        if (ACCOUNT_CODE_REGEX.matches(upper)) {
            return ParsedQrPayload.AccountCode(upper)
        }
        return null
    }

    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val source = RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().apply { setHints(qrHints) }.decodeWithState(binaryBitmap).text
        } catch (_: Exception) {
            null
        }
    }

    fun decodeQrFromYuv(
        yPlaneBytes: ByteArray,
        width: Int,
        height: Int
    ): String? {
        return try {
            if (width <= 0 || height <= 0 || yPlaneBytes.size < width * height) return null
            val source = PlanarYUVLuminanceSource(
                yPlaneBytes,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().apply { setHints(qrHints) }.decodeWithState(binaryBitmap).text
        } catch (_: Exception) {
            null
        }
    }
}
