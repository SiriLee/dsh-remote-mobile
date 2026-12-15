package dev.slev.dshremote

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrDecoderTest {

    @Test
    fun `decodes a login url from luminance data`() {
        val text = "http://192.168.1.108:8080/?login=qr#secret"
        val matrix = QRCodeWriter().encode(
            text,
            BarcodeFormat.QR_CODE,
            360,
            360,
            mapOf(EncodeHintType.MARGIN to 2),
        )
        val width = matrix.width
        val height = matrix.height
        val luminance = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                luminance[y * width + x] = if (matrix[x, y]) 0 else -1
            }
        }
        assertEquals(text, QrDecoder().decodeLuminance(luminance, width, height))
    }

    @Test
    fun `blank luminance has no result`() {
        val data = ByteArray(120 * 120) { -1 }
        assertNull(QrDecoder().decodeLuminance(data, 120, 120))
    }

    @Test
    fun `mismatched buffer size is rejected`() {
        assertNull(QrDecoder().decodeLuminance(ByteArray(10), 100, 100))
    }
}
