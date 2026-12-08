package com.example

import com.example.core.crypto.RecoveryCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryCryptoTest {

    @Test
    fun generateRecoveryCode_matchesFormatAndUniqueness() {
        val generated = (1..25).map { RecoveryCrypto.generateRecoveryCode() }.toSet()
        assertEquals(25, generated.size)
        generated.forEach { code ->
            assertTrue("Expected valid format for $code", RecoveryCrypto.isValidCodeFormat(code))
            assertTrue(code.startsWith("FVM-"))
            assertEquals(18, code.length) // FVM-XXXX-XXXX-XXXX
        }
    }

    @Test
    fun lookupKeyAndPbkdf2Verifier_verifyDeterministicallyAndRejectTampering() {
        val code = RecoveryCrypto.generateRecoveryCode()
        val lookup1 = RecoveryCrypto.deriveLookupKey(code)
        val lookup2 = RecoveryCrypto.deriveLookupKey(code.lowercase().replace("-", " "))

        assertEquals(64, lookup1.length)
        assertEquals(lookup1, lookup2)

        val salt = RecoveryCrypto.generateSaltHex()
        val verifier = RecoveryCrypto.deriveVerifierHash(code, salt)
        assertTrue(RecoveryCrypto.verifyCode(code, salt, verifier))
        assertTrue(RecoveryCrypto.verifyCode(code.lowercase(), salt, verifier))

        val tampered = code.dropLast(1) + if (code.last() == 'A') 'B' else 'A'
        assertFalse(RecoveryCrypto.verifyCode(tampered, salt, verifier))
        assertNotEquals(lookup1, RecoveryCrypto.deriveLookupKey(tampered))
    }

    @Test
    fun qrPayload_roundTripsCleanly() {
        val devId = RecoveryCrypto.generateDeviceId()
        val code = RecoveryCrypto.generateRecoveryCode()
        val qr = RecoveryCrypto.buildQrPayload(devId, code)
        val parsed = RecoveryCrypto.parseQrPayload(qr)

        assertNotNull(parsed)
        assertEquals(devId, parsed!!.deviceId)
        assertEquals(RecoveryCrypto.formatCodeForDisplay(code), parsed.recoveryCode)

        assertNull(RecoveryCrypto.parseQrPayload("https://malicious.example.com/foo"))
    }
}
