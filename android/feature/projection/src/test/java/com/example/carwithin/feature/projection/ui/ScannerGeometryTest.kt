package com.example.carwithin.feature.projection.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannerGeometryTest {
    @Test
    fun backCameraOrientationTracksDisplayRotation() {
        // Typical back sensor (90°) in portrait needs 90°; landscape needs 0°/180°.
        assertEquals(90, cameraDisplayOrientation(false, 90, 0))
        assertEquals(0, cameraDisplayOrientation(false, 90, 90))
        assertEquals(270, cameraDisplayOrientation(false, 90, 180))
        assertEquals(180, cameraDisplayOrientation(false, 90, 270))
    }

    @Test
    fun frontCameraOrientationIsMirrored() {
        assertEquals(90, cameraDisplayOrientation(true, 270, 0))
        assertEquals(0, cameraDisplayOrientation(true, 270, 90))
    }

    @Test
    fun rotatedPreviewDimensionsSwapForQuarterTurns() {
        assertEquals(720 to 1280, rotatedPreviewDimensions(1280, 720, 90))
        assertEquals(720 to 1280, rotatedPreviewDimensions(1280, 720, 270))
        assertEquals(1280 to 720, rotatedPreviewDimensions(1280, 720, 0))
        assertEquals(1280 to 720, rotatedPreviewDimensions(1280, 720, 180))
    }

    @Test
    fun portraitPreviewCenterCropsWithoutStretching() {
        // Container 1080x1020, portrait preview 720x1280: scale by width.
        val (width, height) = centerCropDimensions(1080, 1020, 720, 1280)
        assertEquals(1080, width)
        assertEquals(1920, height)
        assertAspect(720, 1280, width, height)
    }

    @Test
    fun landscapePreviewCenterCropsWideContainerWithoutStretching() {
        assertEquals(1920, centerCropDimensions(1920, 1020, 1280, 720).first)
        assertEquals(1080, centerCropDimensions(1920, 1020, 1280, 720).second)
    }

    @Test
    fun landscapePreviewCenterCropsSquareContainerWithoutStretching() {
        // Container 1080x1020 with 16:9 content: fit height and crop the sides.
        val (width, height) = centerCropDimensions(1080, 1020, 1280, 720)
        assertEquals(1814, width)
        assertEquals(1020, height)
        assertAspect(1280, 720, width, height)
    }

    private fun assertAspect(contentWidth: Int, contentHeight: Int, width: Int, height: Int) {
        val expected = contentWidth.toDouble() / contentHeight
        val actual = width.toDouble() / height
        assertTrue("aspect $actual should match $expected", kotlin.math.abs(actual - expected) < 0.01)
    }
}
