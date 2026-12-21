package com.example.carwithin.core.model.profile

import com.example.carwithin.core.model.instrument.KymcoH150Spec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveCanvasTest {
    @Test fun kymcoCanvasFitsEncoderBudgetAndPanelArea() {
        val profile = StreamProfile.kymcoH150()
        assertEquals(1600 to 700, CanvasPolicy.instrumentCanvas(profile, OutputDisplayArea()))
        assertEquals(800 to 384, CanvasPolicy.instrumentCanvas(profile, OutputDisplayArea(), 800, 384))
        assertEquals(480 to 800, CanvasPolicy.instrumentCanvas(profile, OutputDisplayArea(), 480, 800))
        assertEquals(1552 to 660, CanvasPolicy.instrumentCanvas(profile, OutputDisplayArea(24, 24, 10, 30)))
    }

    @Test fun instrumentProportionalModeUpscalesKymcoCanvas() {
        val spec = KymcoH150Spec
        assertEquals(
            1920 to 840,
            CanvasPolicy.resolve(CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL, spec, 1080 to 2400),
        )
        assertEquals(
            1600 to 704,
            CanvasPolicy.resolve(CarLifeResolutionMode.INSTRUMENT_SMOOTH, spec, 1080 to 2400),
        )
        assertEquals(
            CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL,
            CanvasPolicy.defaultMode(spec),
        )
    }

    @Test fun followOutputButIgnoreMinorResize() {
        assertTrue(CanvasPolicy.needsCanvasChange(848 to 480, 1376 to 980))
        assertTrue(CanvasPolicy.needsCanvasChange(1376 to 980, 1854 to 944))
        assertFalse(CanvasPolicy.needsCanvasChange(1854 to 944, 1854 to 934))
        assertFalse(CanvasPolicy.needsCanvasChange(1920 to 1080, 1280 to 720))
        assertTrue(CanvasPolicy.needsCanvasChange(848 to 480, 1920 to 1080))
        assertFalse(CanvasPolicy.needsCanvasChange(1600 to 700, 1600 to 700))
    }
}
