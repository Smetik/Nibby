package ru.ngknn.nibby.data.hardware

import com.google.zxing.BarcodeFormat
import com.google.zxing.oned.EAN13Writer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class BarcodeFrameDecoderTest {
    private val decoder = BarcodeFrameDecoder()

    @Test
    fun decodesRotatedBarcodeWithPaddedRows() {
        val barcode = "4601234567893"
        val image = EAN13Writer().encode(barcode, BarcodeFormat.EAN_13, 270, 72)
        val width = image.height
        val height = image.width
        val stride = width + 8
        val buffer = ByteBuffer.allocate(4 + stride * height)
        buffer.position(4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                buffer.put(4 + y * stride + x, if (image[height - 1 - y, x]) 0 else -1)
            }
        }

        assertEquals(barcode, decoder.decode(buffer, stride, 1, width, height, 90))
    }

    @Test
    fun emptyFrameDoesNotProduceBarcode() {
        assertNull(decoder.decode(ByteBuffer.allocate(80 * 80), 80, 1, 80, 80, 0))
    }
}
