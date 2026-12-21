package com.example.carwithin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF

internal enum class InstrumentModel(val title: String, val profile: StreamProfile?) {
    KYMCO_H150("光阳 H150（25 款）", StreamProfile.kymcoH150());

    val isInstrument get() = profile != null
    val usesNamedAp get() = this == KYMCO_H150
    val supportsPeer get() = isInstrument
    val supportsAp get() = supportsPeer
    val p2pOnly get() = false
    val usesManualGateway get() = false
    val apGateway: String? get() = null

    fun matches(name: String?) = when (this) {
        KYMCO_H150 -> name?.startsWith("EASYCONN_5G-", ignoreCase = true) == true
    }

    fun matchesP2p(name: String?, showAll: Boolean): Boolean =
        supportsPeer && !name.isNullOrBlank() && (showAll || matches(name))
}

/** The decoder owns its input bitmap. Copy once only for an active instrument output. */
internal class VideoPreview {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var bitmap: Bitmap? = null
    private var serial = 0L
    private var frameObserver: Runnable? = null

    @Synchronized
    fun update(frame: Bitmap) {
        val previous = bitmap
        val target = if (previous?.width == frame.width && previous.height == frame.height) {
            previous
        } else {
            previous?.recycle()
            Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888).also { bitmap = it }
        }
        Canvas(target).drawBitmap(frame, 0f, 0f, paint)
        serial++
        frameObserver?.run()
    }

    @Synchronized
    fun clear() {
        bitmap?.recycle()
        bitmap = null
        serial++
    }

    fun source(profile: StreamProfile, displayArea: OutputDisplayArea): MirrorSession.FrameSource = object : MirrorSession.FrameSource {
        private var drawn = -1L
        private var fresh = false
        private var updates = 0L
        private val area = RectF()

        override fun draw(canvas: Canvas, paint: Paint, frame: Int): Boolean = synchronized(this@VideoPreview) {
            val picture = bitmap ?: return@synchronized false
            if (drawn != serial) {
                val displayArea = displayArea.bounded(canvas.width, canvas.height)
                val usableWidth = canvas.width - displayArea.left - displayArea.right
                val usableHeight = canvas.height - displayArea.top - displayArea.bottom
                val bounds = profile.rect(picture.width, picture.height, usableWidth, usableHeight)
                area.set(displayArea.left + bounds[0], displayArea.top + bounds[1],
                    displayArea.left + bounds[2], displayArea.top + bounds[3])
                canvas.drawColor(Color.BLACK)
                canvas.save()
                canvas.clipRect(displayArea.left, displayArea.top, canvas.width - displayArea.right, canvas.height - displayArea.bottom)
                canvas.drawBitmap(picture, null, area, this@VideoPreview.paint)
                canvas.restore()
                drawn = serial
                fresh = true
                updates++
            }
            true
        }

        override fun hasFreshFrame(): Boolean = synchronized(this@VideoPreview) {
            bitmap != null && (drawn != serial || fresh)
        }
        override fun freshFrame() = fresh
        override fun observeFrames(listener: Runnable?): Boolean = synchronized(this@VideoPreview) {
            frameObserver = listener
            true
        }
        override fun freshFrames() = updates
        override fun submitted() { fresh = false }
    }
}

internal class InstrumentOutput(
    context: Context,
    route: P2pController.Route,
    profile: StreamProfile,
    preview: VideoPreview?,
    displayArea: OutputDisplayArea,
    onGeometry: (Int, Int) -> Unit,
    onStatus: (String) -> Unit,
    onLog: (String) -> Unit,
    onFinished: (String?) -> Unit,
    onAcknowledged: (Long) -> Unit,
    onTransportLost: (String) -> Unit,
) {
    private val session = MirrorSession(context, route, profile, preview?.source(profile, displayArea), object : MirrorSession.Listener {
        override fun log(message: String) {
            if (!message.startsWith("FPS：") && !message.startsWith("手机耗时") &&
                !message.startsWith("新来源帧") && !message.startsWith("封包/发送") &&
                !message.startsWith("节奏：")) onLog(message)
        }
        override fun geometry(width: Int, height: Int) = onGeometry(width, height)
        override fun stats(message: String) = onStatus(message)
        override fun finished() = onFinished(null)
        override fun finished(reason: String?) = onFinished(reason)
        override fun acknowledged(elapsed: Long) = onAcknowledged(elapsed)
        override fun transportLost(reason: String) = onTransportLost(reason)
    })

    fun run() = session.run()
    fun stop() = session.stop()

    companion object {
        const val WIDTH = 848
        const val HEIGHT = 480
        const val FPS = 20
    }
}
