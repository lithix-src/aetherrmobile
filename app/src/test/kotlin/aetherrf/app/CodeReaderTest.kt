package aetherrf.app

import aetherrf.app.ui.CodeReader
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeReaderTest {
    private val link = "https://station.example.ts.net/#sign-in=rfc_madeupmadeupmadeupmadeup"
    private val side = 320
    private val stride = 352 // Cameras pad their rows.

    private fun picture(dark: Int, light: Int): ByteArray {
        val code = QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, side, side)
        return ByteArray(stride * side) { i -> (if (i % stride < side && code[i % stride, i / stride]) dark else light).toByte() }
    }

    @Test fun `it reads the code of a station`() = assertEquals(link, CodeReader.read(picture(20, 230), stride, side, side))
    @Test fun `it reads a code in a dark terminal`() = assertEquals(link, CodeReader.read(picture(230, 20), stride, side, side))
    @Test fun `a last row that is cut short is fine`() = assertEquals(link, CodeReader.read(picture(20, 230).copyOf(stride * side - 32), stride, side, side))
    @Test fun `a picture without a code has none`() = assertNull(CodeReader.read(ByteArray(stride * side) { 90 }, stride, side, side))
}
