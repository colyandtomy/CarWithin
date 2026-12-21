package com.example.carwithin.core.model.profile

import com.example.carwithin.core.model.instrument.InstrumentSpec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Pure canvas negotiation math extracted from the verified KYMCO implementation. */
object CanvasPolicy {
    fun defaultMode(spec: InstrumentSpec): CarLifeResolutionMode = ProjectionDefaults.DEFAULT_RESOLUTION_MODE

    /** Keep the native aspect inside the phone encoder budget, accounting for the usable panel. */
    fun instrumentCanvas(
        profile: StreamProfile,
        area: OutputDisplayArea,
        width: Int = profile.width(),
        height: Int = profile.height(),
    ): CanvasSize {
        val inset = area.bounded(width, height)
        val w = width - inset.left - inset.right
        val h = height - inset.top - inset.bottom
        val scale = min(1920.0 / max(w, h), min(1080.0 / min(w, h), max(1.0, 320.0 / min(w, h))))
        val x = (w * scale).toInt() and -2
        val y = (h * scale).toInt() and -2
        if (min(x, y) < 320) return ProjectionDefaults.WIDTH to ProjectionDefaults.HEIGHT
        return if (profile.rotation() % 180 == 0) x to y else y to x
    }

    fun needsCanvasChange(current: CanvasSize, wanted: CanvasSize): Boolean {
        val (w, h) = current
        val (x, y) = wanted
        val aspect = abs(w * y - h * x) > max(w * y, h * x) * .03
        return aspect || x > w * 1.25 || y > h * 1.25
    }

    fun proportionalCanvasSize(
        sourceWidth: Int,
        sourceHeight: Int,
        forceLandscape: Boolean,
        maxLong: Int = 1920,
        maxShort: Int = 1080,
    ): CanvasSize {
        val rawW = sourceWidth.coerceAtLeast(1)
        val rawH = sourceHeight.coerceAtLeast(1)
        val (w, h) = if (forceLandscape && rawH > rawW) rawH to rawW else rawW to rawH
        val landscape = w >= h
        val limitW = if (landscape) maxLong else maxShort
        val limitH = if (landscape) maxShort else maxLong
        val scale = minOf(limitW.toDouble() / w, limitH.toDouble() / h)
        fun align8(value: Double, limit: Int): Int {
            val rounded = ((value / 8.0) + 0.5).toInt() * 8
            return rounded.coerceIn(320, limit and -8)
        }
        return align8(w * scale, limitW) to align8(h * scale, limitH)
    }

    fun resolve(mode: CarLifeResolutionMode, spec: InstrumentSpec, phone: CanvasSize): CanvasSize {
        val (phoneWidth, phoneHeight) = phone
        return when (mode) {
            CarLifeResolutionMode.PHONE_PROPORTIONAL ->
                proportionalCanvasSize(phoneWidth, phoneHeight, forceLandscape = true)
            CarLifeResolutionMode.INSTRUMENT_SMOOTH -> {
                val profile = spec.profile
                val maxLong = maxOf(1104, maxOf(profile.width(), profile.height())).coerceAtMost(1920)
                val maxShort = maxOf(720, minOf(profile.width(), profile.height())).coerceAtMost(1080)
                proportionalCanvasSize(profile.width(), profile.height(), forceLandscape = false, maxLong = maxLong, maxShort = maxShort)
            }
            CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL ->
                proportionalCanvasSize(spec.profile.width(), spec.profile.height(), forceLandscape = false)
            CarLifeResolutionMode.HD_1080 -> 1920 to 1080
            CarLifeResolutionMode.HD_900 -> 1600 to 900
            CarLifeResolutionMode.HD_720 -> 1280 to 720
            CarLifeResolutionMode.SD_480 -> ProjectionDefaults.WIDTH to ProjectionDefaults.HEIGHT
        }
    }

    /** Preferred input canvas before the CarLife session starts. */
    fun preferredCanvas(
        spec: InstrumentSpec,
        mode: CarLifeResolutionMode,
        fullAmap: Boolean,
        displayArea: OutputDisplayArea,
        phone: CanvasSize,
    ): CanvasSize = if (fullAmap) resolve(mode, spec, phone)
    else instrumentCanvas(spec.profile, displayArea)
}
