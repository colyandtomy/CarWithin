package com.example.carwithin.feature.projection.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.widget.FrameLayout
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.FormatException
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import kotlin.math.abs

/**
 * Minimal camera preview + QR decoder built on the platform camera and ZXing's pure-JVM core,
 * so the app does not need CameraX or a scanner library. Preview frames are decoded off the main
 * thread; decoded text is delivered on the main thread.
 *
 * The preview is laid out with center-crop sizing and re-evaluated when the display rotates so
 * the camera image is never stretched. When a QR code is detected in a frame but cannot be
 * decoded yet, the preview zooms in smoothly to help recognition.
 */
@Suppress("DEPRECATION")
class QrScannerView(context: Context) : FrameLayout(context) {
    var onDecoded: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null

    private val preview = TextureView(context)
    private val main = Handler(Looper.getMainLooper())
    private val reader = MultiFormatReader().apply {
        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
    }
    private val displayManager =
        context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

    private var camera: Camera? = null
    private var cameraId = 0
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var previewWidth = 0
    private var previewHeight = 0
    private var hasPreviewSize = false
    @Volatile
    private var displayOrientation = 90
    private var decoding = false
    private var torch = false
    private var released = false

    // Only touched on the decode worker thread.
    private var zoomed = false
    private var detectedStreak = 0
    private var missingStreak = 0

    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(
            surfaceTexture: SurfaceTexture,
            width: Int,
            height: Int,
        ) {
            if (released) return
            val worker = HandlerThread("QrScannerCamera").also { it.start() }
            thread = worker
            val workerHandler = Handler(worker.looper)
            handler = workerHandler
            workerHandler.post { openCamera(surfaceTexture) }
        }

        override fun onSurfaceTextureSizeChanged(
            surfaceTexture: SurfaceTexture,
            width: Int,
            height: Int,
        ) = Unit

        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
            release()
            return true
        }

        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != Display.DEFAULT_DISPLAY || released) return
            val orientation = computeDisplayOrientation(cameraId)
            if (orientation == displayOrientation) return
            displayOrientation = orientation
            handler?.post {
                val active = camera ?: return@post
                runCatching { active.setDisplayOrientation(orientation) }
            }
            preview.requestLayout()
            requestLayout()
        }
    }

    init {
        clipChildren = true
        preview.surfaceTextureListener = surfaceListener
        addView(
            preview,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER),
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        displayManager.registerDisplayListener(displayListener, main)
    }

    override fun onDetachedFromWindow() {
        displayManager.unregisterDisplayListener(displayListener)
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(width, height)
        if (!hasPreviewSize || previewWidth <= 0 || previewHeight <= 0) {
            preview.measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
            )
            return
        }
        val (contentWidth, contentHeight) =
            rotatedPreviewDimensions(previewWidth, previewHeight, displayOrientation)
        val (childWidth, childHeight) =
            centerCropDimensions(width, height, contentWidth, contentHeight)
        preview.measure(
            MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = right - left
        val height = bottom - top
        val childWidth = preview.measuredWidth
        val childHeight = preview.measuredHeight
        val childLeft = (width - childWidth) / 2
        val childTop = (height - childHeight) / 2
        preview.layout(childLeft, childTop, childLeft + childWidth, childTop + childHeight)
    }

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
        if (released) return
        released = true
        preview.animate().cancel()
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
            val id = findBackCameraId()
            if (id < 0) throw IllegalStateException("未找到可用相机")
            cameraId = id
            val active = Camera.open(id) ?: throw IllegalStateException("未找到可用相机")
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
            val orientation = computeDisplayOrientation(id)
            displayOrientation = orientation
            active.setDisplayOrientation(orientation)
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
                    val result = decode(data, width, height)
                    decoding = false
                    runCatching { cam.addCallbackBuffer(data) }
                    updateDetection(result.detected)
                    val text = result.text
                    if (text != null && !released) main.post { onDecoded?.invoke(text) }
                } ?: run {
                    decoding = false
                    runCatching { cam.addCallbackBuffer(data) }
                }
            }
            active.startPreview()
            hasPreviewSize = true
            zoomed = false
            detectedStreak = 0
            missingStreak = 0
            main.post {
                preview.scaleX = 1f
                preview.scaleY = 1f
                requestLayout()
            }
        } catch (error: Throwable) {
            releaseCamera()
            if (!released) {
                main.post { onError?.invoke("无法打开相机：${error.message ?: "未知错误"}") }
            }
        }
    }

    private fun findBackCameraId(): Int {
        val count = runCatching { Camera.getNumberOfCameras() }.getOrDefault(0)
        for (index in 0 until count) {
            val info = Camera.CameraInfo()
            runCatching { Camera.getCameraInfo(index, info) }.getOrNull() ?: continue
            if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) return index
        }
        return if (count > 0) 0 else -1
    }

    private fun computeDisplayOrientation(id: Int): Int {
        val info = Camera.CameraInfo()
        runCatching { Camera.getCameraInfo(id, info) }.getOrElse { return 90 }
        val degrees = when (displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        return cameraDisplayOrientation(
            frontFacing = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT,
            cameraOrientation = info.orientation,
            displayRotationDegrees = degrees,
        )
    }

    private class ScanResult(val text: String?, val detected: Boolean)

    private fun decode(data: ByteArray, width: Int, height: Int): ScanResult {
        val source = PlanarYUVLuminanceSource(data, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        return try {
            ScanResult(reader.decodeWithState(bitmap).text, detected = true)
        } catch (_: NotFoundException) {
            // No QR finder pattern in the frame.
            ScanResult(null, detected = false)
        } catch (_: ChecksumException) {
            // Finder pattern found, but the payload could not be corrected/decoded yet.
            ScanResult(null, detected = true)
        } catch (_: FormatException) {
            // Finder pattern found, but the payload could not be decoded yet.
            ScanResult(null, detected = true)
        } catch (_: Throwable) {
            ScanResult(null, detected = false)
        } finally {
            reader.reset()
        }
    }

    private fun updateDetection(detected: Boolean) {
        if (released) return
        if (detected) {
            missingStreak = 0
            detectedStreak++
            if (!zoomed && detectedStreak >= ZOOM_IN_FRAMES) {
                zoomed = true
                main.post { applyZoom(true) }
            }
        } else {
            detectedStreak = 0
            missingStreak++
            if (zoomed && missingStreak >= ZOOM_OUT_FRAMES) {
                zoomed = false
                main.post { applyZoom(false) }
            }
        }
    }

    private fun applyZoom(enlarge: Boolean) {
        if (released) return
        preview.animate().cancel()
        val target = if (enlarge) ZOOM_FACTOR else 1f
        preview.animate()
            .scaleX(target)
            .scaleY(target)
            .setDuration(ZOOM_DURATION_MS)
            .start()
    }

    private fun releaseCamera() {
        val active = camera
        camera = null
        if (active == null) return
        runCatching { active.setPreviewCallbackWithBuffer(null) }
        runCatching { active.stopPreview() }
        runCatching { active.release() }
    }

    private companion object {
        const val ZOOM_FACTOR = 1.6f
        const val ZOOM_DURATION_MS = 220L
        const val ZOOM_IN_FRAMES = 2
        const val ZOOM_OUT_FRAMES = 8
    }
}
