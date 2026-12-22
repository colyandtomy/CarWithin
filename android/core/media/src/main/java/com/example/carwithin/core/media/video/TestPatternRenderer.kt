package com.example.carwithin.core.media.video

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.util.Locale

/** 848×480 animated test pattern (7 colour bars, title, frame/time, moving square, footer). */
object TestPatternRenderer {
    const val WIDTH = 848
    const val HEIGHT = 480
    const val FPS = 20
    private val COLORS = intArrayOf(
        0xffeaeaea.toInt(), 0xffffff00.toInt(), 0xff00ffff.toInt(), 0xff00dd33.toInt(),
        0xffff00ff.toInt(), 0xffff3030.toInt(), 0xff3030ff.toInt(),
    )

    @JvmOverloads
    fun draw(canvas: Canvas, paint: Paint, frame: Int, fps: Int = FPS) {
        canvas.drawColor(0xff101a2b.toInt())
        for (i in COLORS.indices) {
            paint.color = COLORS[i]
            canvas.drawRect(i * WIDTH / 7f, 0f, (i + 1) * WIDTH / 7f, 130f, paint)
        }
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        paint.textSize = 43f
        canvas.drawText("CARWITHIN", 32f, 204f, paint)
        paint.textSize = 25f
        canvas.drawText("H.264  |  TARGET $fps FPS", 32f, 254f, paint)
        paint.textSize = 33f
        canvas.drawText(
            String.format(Locale.US, "FRAME %06d  TIME %05.2fs", frame, frame / fps.toDouble()),
            32f, 320f, paint,
        )
        paint.color = 0xff29d5a1.toInt()
        val x = 32f + (frame * 9) % 700
        canvas.drawRoundRect(x, 360f, x + 76f, 415f, 12f, 12f, paint)
        paint.color = Color.WHITE
        paint.textSize = 20f
        canvas.drawText("P2P / UDP 5012 + RTCP 5013", 32f, 458f, paint)
    }
}
