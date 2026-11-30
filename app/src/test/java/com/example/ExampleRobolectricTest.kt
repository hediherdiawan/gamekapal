package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.network.QrCodeUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Skyshift Arena", appName)
    }

    @Test
    fun `qr uri generation and parsing works offline`() {
        val uri = QrCodeUtils.buildUri("192.168.1.55", 27888, "4829")
        val parsed = QrCodeUtils.parseQrContent(uri)
        assertNotNull(parsed)
        assertEquals("192.168.1.55", parsed?.ip)
        assertEquals(27888, parsed?.port)
        assertEquals("4829", parsed?.roomCode)

        val bmp = QrCodeUtils.generateQrBitmap(uri, 128)
        assertNotNull(bmp)
    }
}
