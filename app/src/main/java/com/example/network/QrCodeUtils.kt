package com.example.network

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

data class JoinQrPayload(
    val ip: String,
    val port: Int,
    val roomCode: String
)

object QrCodeUtils {

    fun buildUri(ip: String, port: Int, roomCode: String): String {
        return "skyshift://join?ip=$ip&port=$port&code=$roomCode"
    }

    fun parseQrContent(raw: String): JoinQrPayload? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("skyshift://", ignoreCase = true)) {
            return try {
                val uri = Uri.parse(trimmed)
                val ip = uri.getQueryParameter("ip")?.trim().orEmpty()
                val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 27888
                val code = uri.getQueryParameter("code")?.trim().orEmpty()
                if (ip.isNotEmpty()) JoinQrPayload(ip, port, code) else null
            } catch (_: Exception) {
                null
            }
        }

        // Fallback format: ip:port|code or ip:port
        val parts = trimmed.split("|")
        val hostPart = parts[0].trim()
        val codePart = parts.getOrNull(1)?.trim().orEmpty()
        val colonIdx = hostPart.lastIndexOf(':')
        return if (colonIdx > 0) {
            val ip = hostPart.substring(0, colonIdx).trim()
            val port = hostPart.substring(colonIdx + 1).trim().toIntOrNull() ?: 27888
            if (ip.isNotEmpty()) JoinQrPayload(ip, port, codePart) else null
        } else {
            null
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 420): ImageBitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.MARGIN to 1
            )
            val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (bitMatrix[x, y]) Color.BLACK else Color.WHITE)
                }
            }
            bmp.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }
}
