package ru.ngknn.nibby.data.hardware

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import java.nio.ByteBuffer

/** Читает товарный штрихкод из яркостного канала кадра */
internal class BarcodeFrameDecoder {
    private val reader =
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to
                        listOf(BarcodeFormat.EAN_13, BarcodeFormat.EAN_8, BarcodeFormat.UPC_A, BarcodeFormat.ITF),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }

    /** Учитывает поворот кадра, смещение и отступы между строками */
    fun decode(
        buffer: ByteBuffer,
        rowStride: Int,
        pixelStride: Int,
        width: Int,
        height: Int,
        rotation: Int,
    ): String? {
        val offset = buffer.position()
        val rotate = rotation % 180 != 0
        val rowWidth = if (rotate) height else width
        val rows = if (rotate) width else height
        val luminance = ByteArray(rowWidth * rows)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = if (rotate) x * height + height - 1 - y else y * width + x
                luminance[index] = buffer.get(offset + y * rowStride + x * pixelStride)
            }
        }
        val image = PlanarYUVLuminanceSource(luminance, rowWidth, rows, 0, 0, rowWidth, rows, false)
        return try {
            reader.decodeWithState(BinaryBitmap(HybridBinarizer(image))).text
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
    }
}
