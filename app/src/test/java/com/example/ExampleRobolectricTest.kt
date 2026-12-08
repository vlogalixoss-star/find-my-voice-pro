package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.card.QrCodeHelper
import com.example.core.crypto.RecoveryCrypto
import com.example.data.local.AppLanguage
import com.example.ui.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appResources_andLocalizedStringsAreConfigured() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Find My Voice Pro", appName)

        val ar = stringsFor(AppLanguage.AR)
        val fr = stringsFor(AppLanguage.FR)
        val en = stringsFor(AppLanguage.EN)
        assertEquals(9, ar.howToUseSteps.size)
        assertEquals(9, fr.howToUseSteps.size)
        assertEquals(9, en.howToUseSteps.size)
    }

    @Test
    fun recoveryQrBitmapGeneration_producesSquareBitmap() {
        val deviceId = RecoveryCrypto.generateDeviceId()
        val code = RecoveryCrypto.generateRecoveryCode()
        val payload = RecoveryCrypto.buildQrPayload(deviceId, code)
        val qrBitmap = QrCodeHelper.generateQrBitmap(payload, 240)
        assertNotNull(qrBitmap)
        assertEquals(240, qrBitmap.width)
        assertEquals(240, qrBitmap.height)
        assertTrue(RecoveryCrypto.isValidCodeFormat(code))
    }
}
