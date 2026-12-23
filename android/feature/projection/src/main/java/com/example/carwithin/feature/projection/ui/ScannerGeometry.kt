package com.example.carwithin.feature.projection.ui

import kotlin.math.ceil

/** Geometry helpers for the QR preview: rotation-aware sizing and center-crop, kept pure for tests. */

/** Clockwise rotation (0/90/180/270) the camera preview needs to match the display. */
internal fun cameraDisplayOrientation(
    frontFacing: Boolean,
    cameraOrientation: Int,
    displayRotationDegrees: Int,
): Int = if (frontFacing) {
    val result = (cameraOrientation + displayRotationDegrees) % 360
    (360 - result) % 360
} else {
    (cameraOrientation - displayRotationDegrees + 360) % 360
}

/** Preview dimensions after [displayOrientation] has rotated the raw camera buffer. */
internal fun rotatedPreviewDimensions(
    previewWidth: Int,
    previewHeight: Int,
    displayOrientation: Int,
): Pair<Int, Int> = if (displayOrientation % 180 == 90) {
    previewHeight to previewWidth
} else {
    previewWidth to previewHeight
}

/**
 * Size that fills a [containerWidth] x [containerHeight] window with content of
 * [contentWidth] x [contentHeight], preserving aspect ratio and cropping the overflow.
 */
internal fun centerCropDimensions(
    containerWidth: Int,
    containerHeight: Int,
    contentWidth: Int,
    contentHeight: Int,
): Pair<Int, Int> {
    val width = containerWidth.coerceAtLeast(1)
    val height = containerHeight.coerceAtLeast(1)
    if (contentWidth <= 0 || contentHeight <= 0) return width to height
    val scale = maxOf(width.toFloat() / contentWidth, height.toFloat() / contentHeight)
    val scaledWidth = ceil(contentWidth * scale).toInt().coerceAtLeast(width)
    val scaledHeight = ceil(contentHeight * scale).toInt().coerceAtLeast(height)
    return scaledWidth to scaledHeight
}
