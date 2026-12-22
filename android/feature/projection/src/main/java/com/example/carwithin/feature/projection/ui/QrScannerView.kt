package com.example.carwithin.feature.projection.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.TextureView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlin.math.abs

/**
 * Minimal camera preview + QR decoder built on the platform camera and ZXing's pure-JVM core,
 * so the app does not need CameraX or a scanner library. Preview frames are decoded off the main
 * thread; decoded text is delivered on the main thread.
 */
@Suppress("DEPRECATION")
class QrScannerView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    var onDecoded: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private var camera: Camera? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val main = Handler(Looper.getMainLooper())
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }
    private var previewWidth = 0
    private var previewHeight = 0
    private var decoding = false
    private var torch = false
    private var released = false

    init {
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (released) return
        val worker = HandlerThread("QrScannerCamera").also { it.start() }
        thread = worker
        val workerHandler = Handler(worker.looper)
        handler = workerHandler
        workerHandler.post { openCamera(surfaceTexture) }
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit

    fun setTorch(enabled: Boolean) {
        if (torch == enabled) return
        torch = enabled
        handler?.post {
            val active = camera ?: return@post
            runCatching {
                val parameters = active.parameters
                val modes = parameters.supportedFlashModes.orEmpty()
                val desired = if (enabled) {
                    Camera.Parameters.FLASH_MODE_TORCH
                } else {
                    Camera.Parameters.FLASH_MODE_OFF
                }
                if (modes.contains(desired)) {
                    parameters.flashMode = desired
                    active.parameters = parameters
                }
            }.onFailure {
                if (enabled) main.post { onError?.invoke("无法开启手电筒") }
            }
        }
    }

    fun release() {
        released = true
        val worker = thread
        val workerHandler = handler
        thread = null
        handler = null
        val close = Runnable {
            releaseCamera()
            worker?.quitSafely()
        }
        if (workerHandler != null) workerHandler.post(close) else close.run()
    }

    private fun openCamera(surfaceTexture: SurfaceTexture) {
        if (released) return
        try {
            val active = Camera.open() ?: throw IllegalStateException("未找到可用相机")
            camera = active
            val parameters = active.parameters
            val size = parameters.supportedPreviewSizes.orEmpty()
                .filter { it.width in 640..1280 }
                .minByOrNull { abs(it.width * 9 - it.height * 16) }
                ?: parameters.supportedPreviewSizes.orEmpty().firstOrNull()
                ?: throw IllegalStateException("相机没有可用的预览尺寸")
            previewWidth = size.width
            previewHeight = size.height
            parameters.setPreviewSize(size.width, size.height)
            if (parameters.supportedFocusModes.orEmpty().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                parameters.focusMode = Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE
            }
            if (torch && parameters.supportedFlashModes.orEmpty().contains(Camera.Parameters.FLASH_MODE_TORCH)) {
                parameters.flashMode = Camera.Parameters.FLASH_MODE_TORCH
            }
            active.parameters = parameters
            active.setDisplayOrientation(90)
            active.setPreviewTexture(surfaceTexture)
            val frameSize = previewWidth * previewHeight * 3 / 2
            active.addCallbackBuffer(ByteArray(frameSize))
            active.addCallbackBuffer(ByteArray(frameSize))
            active.setPreviewCallbackWithBuffer { data, cam ->
                if (data == null || released) return@setPreviewCallbackWithBuffer
                if (decoding) {
                    cam.addCallbackBuffer(data)
                    return@setPreviewCallbackWithBuffer
                }
                decoding = true
                val width = previewWidth
                val height = previewHeight
                handler?.post {
                    val text = decode(data, width, height)
                    decoding = false
                    runCatching { cam.addCallbackBuffer(data) }
                    if (text != null && !released) main.post { onDecoded?.invoke(text) }
                } ?: run {
                    decoding = false
                    runCatching { cam.addCallbackBuffer(data) }
                }
            }
            active.startPreview()
        } catch (error: Throwable) {
            releaseCamera()
            if (!released) {
                main.post { onError?.invoke("无法打开相机：${error.message ?: "未知错误"}") }
            }
        }
    }

    private fun decode(data: ByteArray, width: Int, height: Int): String? = try {
        val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: Throwable) {
        null
    } finally {
        reader.reset()
    }

    private fun releaseCamera() {
        val active = camera
        camera = null
        if (active == null) return
        runCatching { active.setPreviewCallbackWithBuffer(null) }
        runCatching { active.stopPreview() }
        runCatching { active.release() }
    }
}
