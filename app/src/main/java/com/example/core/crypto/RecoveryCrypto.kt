package com.example.core.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Cryptographic utilities for Device Identity and Phone Recovery Codes.
 * Never transmits or stores plaintext recovery codes on Firestore.
 */
object RecoveryCrypto {

    private const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val CODE_PREFIX = "FVM"
    private const val LOOKUP_DOMAIN = "FINDMYVOICE_LOOKUP_V1:"
    private const val PBKDF2_ALGO = "PBKDF2WithHmacSHA256"
    private const val PBKDF2_ITERATIONS = 10_000
    private const val PBKDF2_KEY_BITS = 256
    private val secureRandom = SecureRandom()

    /**
     * Generates a unique device identifier safe for Firestore document IDs.
     */
    fun generateDeviceId(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02x".format(it) }
        return "dev_$hex"
    }

    /**
     * Generates a high-entropy random Recovery Code formatted as FVM-XXXX-XXXX-XXXX.
     * 12 symbols over 32-char unambiguous Base32 alphabet = 60 bits of entropy.
     */
    fun generateRecoveryCode(): String {
        val groups = List(3) {
            buildString(4) {
                repeat(4) {
                    append(ALPHABET[secureRandom.nextInt(ALPHABET.length)])
                }
            }
        }
        return "$CODE_PREFIX-${groups[0]}-${groups[1]}-${groups[2]}"
    }

    /**
     * Normalizes user-entered recovery codes (strips dashes/spaces, uppercases).
     */
    fun normalizeCode(raw: String): String {
        return raw.trim()
            .uppercase()
            .replace("-", "")
            .replace(" ", "")
    }

    fun isValidCodeFormat(raw: String): Boolean {
        val norm = normalizeCode(raw)
        if (norm.length != 15 || !norm.startsWith(CODE_PREFIX)) return false
        val body = norm.removePrefix(CODE_PREFIX)
        return body.length == 12 && body.all { it in ALPHABET }
    }

    fun formatCodeForDisplay(raw: String): String {
        val norm = normalizeCode(raw)
        if (norm.length != 15) return raw.trim().uppercase()
        return "${norm.substring(0, 3)}-${norm.substring(3, 7)}-${norm.substring(7, 11)}-${norm.substring(11, 15)}"
    }

    /**
     * Returns a masked hint safe to store in cloud metadata (e.g., FVM-••••-••••-4Q6R).
     */
    fun maskCodeHint(code: String): String {
        val norm = normalizeCode(code)
        val tail = if (norm.length >= 4) norm.takeLast(4) else "XXXX"
        return "$CODE_PREFIX-••••-••••-$tail"
    }

    fun generateSaltHex(numBytes: Int = 16): String {
        val bytes = ByteArray(numBytes)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Derives the 64-char SHA-256 lookup key used as the /recovery_links/{lookupKey} document ID.
     */
    fun deriveLookupKey(code: String): String {
        val norm = normalizeCode(code)
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((LOOKUP_DOMAIN + norm).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Derives a salted PBKDF2-HMAC-SHA256 verifier hash to store in /recovery_links.
     */
    fun deriveVerifierHash(code: String, saltHex: String): String {
        val norm = normalizeCode(code)
        val saltBytes = saltHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val spec = PBEKeySpec(norm.toCharArray(), saltBytes, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        val factory = SecretKeyFactory.getInstance(PBKDF2_ALGO)
        val hash = factory.generateSecret(spec).encoded
        return hash.joinToString("") { "%02x".format(it) }
    }

    fun verifyCode(code: String, saltHex: String, expectedVerifierHash: String): Boolean {
        val candidate = deriveVerifierHash(code, saltHex)
        return constantTimeEquals(candidate, expectedVerifierHash)
    }

    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    /**
     * Builds the QR code payload containing version, deviceId, and recovery code.
     * Note: Scanning this QR code still requires username account + server PBKDF2 verification.
     */
    fun buildQrPayload(deviceId: String, recoveryCode: String): String {
        return "fmv1|$deviceId|${formatCodeForDisplay(recoveryCode)}"
    }

    data class ParsedQrPayload(val deviceId: String?, val recoveryCode: String)

    fun parseQrPayload(raw: String): ParsedQrPayload? {
        val trimmed = raw.trim()
        if (trimmed.startsWith("fmv1|")) {
            val parts = trimmed.split("|")
            if (parts.size == 3 && isValidCodeFormat(parts[2])) {
                return ParsedQrPayload(parts[1].ifBlank { null }, formatCodeForDisplay(parts[2]))
            }
            return null
        }
        if (isValidCodeFormat(trimmed)) {
            return ParsedQrPayload(null, formatCodeForDisplay(trimmed))
        }
        return null
    }
}
