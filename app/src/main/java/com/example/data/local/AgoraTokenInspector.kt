package com.example.data.local

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

data class ParsedAgoraTokenInfo(
    val appId: String,
    val channelName: String,
    val rtcUid: Int,
    val isExpired: Boolean
)

/**
 * Cleans user-pasted Agora tokens (e.g. stripping leading labels like
 * "RTC + RTM temp token007..." copied from Agora Console) and inspects Agora
 * AccessToken2 ("007...") payloads locally so QA / Testing Mode calls handle
 * pasted quick-tokens cleanly even when Cloud Functions aren't deployed yet.
 */
object AgoraTokenInspector {

    fun sanitizeToken(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val idx007 = trimmed.indexOf("007")
        if (idx007 >= 0) return trimmed.substring(idx007).replace(Regex("\\s+"), "")
        val idx006 = trimmed.indexOf("006")
        if (idx006 >= 0) return trimmed.substring(idx006).replace(Regex("\\s+"), "")
        return trimmed.replace(Regex("\\s+"), "")
    }

    fun isLikelyHex32(value: String): Boolean =
        value.trim().matches(Regex("^[0-9a-fA-F]{32}$"))

    fun parseToken007(
        rawToken: String,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
    ): ParsedAgoraTokenInfo? {
        val token = sanitizeToken(rawToken)
        if (!token.startsWith("007") || token.length <= 4) return null

        return try {
            val compressed = decodeBase64(token.substring(3))
            val rawBytes = inflateBytes(compressed)
            val buf = ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN)

            // Signature
            val sigLen = buf.getUnsignedShort()
            if (sigLen > buf.remaining()) return null
            buf.position(buf.position() + sigLen)

            // App ID (32-char ASCII)
            val appIdLen = buf.getUnsignedShort()
            if (appIdLen > buf.remaining()) return null
            val appIdBytes = ByteArray(appIdLen)
            buf.get(appIdBytes)
            val appId = String(appIdBytes, Charsets.UTF_8)

            // issueTs, expire, salt, serviceCount
            if (buf.remaining() < 14) return null
            val issueTs = buf.getUnsignedInt()
            val expireDelta = buf.getUnsignedInt()
            buf.getUnsignedInt() // salt
            val serviceCount = buf.getUnsignedShort()

            val isExpired = expireDelta > 0L && (issueTs + expireDelta) < nowEpochSeconds

            var rtcChannel = ""
            var rtcUid = 0

            for (i in 0 until serviceCount) {
                if (buf.remaining() < 4) break
                val serviceType = buf.getUnsignedShort()
                val privCount = buf.getUnsignedShort()
                for (p in 0 until privCount) {
                    if (buf.remaining() < 6) {
                        return ParsedAgoraTokenInfo(appId, rtcChannel, rtcUid, isExpired)
                    }
                    buf.getUnsignedShort() // privilege key
                    buf.getUnsignedInt() // expire timestamp
                }

                when (serviceType) {
                    1 -> { // ServiceRtc
                        rtcChannel = buf.readLenString() ?: ""
                        val uidStr = buf.readLenString().orEmpty()
                        rtcUid = uidStr.toIntOrNull() ?: 0
                    }
                    2 -> { // ServiceRtm
                        buf.readLenString()
                    }
                    4 -> { // ServiceFpa
                        // No extra payload fields
                    }
                    5 -> { // ServiceChat
                        buf.readLenString()
                    }
                    else -> break
                }
            }

            ParsedAgoraTokenInfo(
                appId = appId,
                channelName = rtcChannel,
                rtcUid = rtcUid,
                isExpired = isExpired
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBase64(input: String): ByteArray {
        val clean = input.filter { !it.isWhitespace() }
        val out = ByteArrayOutputStream((clean.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (ch in clean) {
            if (ch == '=') break
            val val6 = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> throw IllegalArgumentException("Invalid Base64 char: $ch")
            }
            buffer = (buffer shl 6) or val6
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    private fun inflateBytes(input: ByteArray): ByteArray {
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            while (!inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count == 0 && inflater.needsInput()) break
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun ByteBuffer.getUnsignedShort(): Int = short.toInt() and 0xFFFF

    private fun ByteBuffer.getUnsignedInt(): Long = int.toLong() and 0xFFFFFFFFL

    private fun ByteBuffer.readLenString(): String? {
        if (remaining() < 2) return null
        val len = getUnsignedShort()
        if (len > remaining()) return null
        val bytes = ByteArray(len)
        get(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
