package com.example.carwithin.core.media.codec

import android.media.Image
import java.nio.ByteBuffer

/** CPU fallback YUV420Flexible writer (extracted from the verified MirrorSession.writeYuv). */
object Yuv420Writer {
    @JvmStatic
    fun writeYuv(image: Image, rgb: IntArray, width: Int, height: Int, yRow: ByteArray) {
        val planes = image.planes
        if (planes.size != 3) throw IllegalStateException("不是三平面 YUV420 图像")
        val y = planes[0].buffer
        val u = planes[1].buffer
        val v = planes[2].buffer
        val y0 = y.position()
        val u0 = u.position()
        val v0 = v.position()
        val ys = planes[0].rowStride
        val yp = planes[0].pixelStride
        val us = planes[1].rowStride
        val up = planes[1].pixelStride
        val vs = planes[2].rowStride
        val vp = planes[2].pixelStride
        for (row in 0 until height) {
            for (col in 0 until width) {
                val color = rgb[row * width + col]
                val r = (color shr 16) and 255
                val g = (color shr 8) and 255
                val b = color and 255
                val luma = clamp(((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte()
                if (yp == 1) yRow[col] = luma else y.put(y0 + row * ys + col * yp, luma)
                if ((row and 1) == 0 && (col and 1) == 0) {
                    var ar = 0
                    var ag = 0
                    var ab = 0
                    for (dy in 0..1) {
                        for (dx in 0..1) {
                            val p = rgb[(row + dy) * width + col + dx]
                            ar += (p shr 16) and 255
                            ag += (p shr 8) and 255
                            ab += p and 255
                        }
                    }
                    ar /= 4
                    ag /= 4
                    ab /= 4
                    u.put(
                        u0 + (row / 2) * us + (col / 2) * up,
                        clamp(((-38 * ar - 74 * ag + 112 * ab + 128) shr 8) + 128).toByte(),
                    )
                    v.put(
                        v0 + (row / 2) * vs + (col / 2) * vp,
                        clamp(((112 * ar - 94 * ag - 18 * ab + 128) shr 8) + 128).toByte(),
                    )
                }
            }
            if (yp == 1) {
                y.position(y0 + row * ys)
                y.put(yRow, 0, width)
            }
        }
    }

    private fun clamp(n: Int): Int = maxOf(0, minOf(255, n))
}
