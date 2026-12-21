package com.example.carwithin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveCanvasTest {
    @Test fun kymcoCanvasFitsEncoderBudgetAndPanelArea() {
        val profile = StreamProfile.kymcoH150()
        assertEquals(1600 to 700, instrumentCanvas(profile, OutputDisplayArea()))
        assertEquals(800 to 384, instrumentCanvas(profile, OutputDisplayArea(), 800, 384))
        assertEquals(480 to 800, instrumentCanvas(profile, OutputDisplayArea(), 480, 800))
        assertEquals(1552 to 660, instrumentCanvas(profile, OutputDisplayArea(24, 24, 10, 30)))
    }

    @Test fun instrumentProportionalModeUpscalesKymcoCanvas() {
        val model = InstrumentModel.KYMCO_H150
        assertEquals(
            1920 to 840,
            resolveCarLifeCanvas(CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL, model, 1080, 2400),
        )
        assertEquals(
            1600 to 704,
            resolveCarLifeCanvas(CarLifeResolutionMode.INSTRUMENT_SMOOTH, model, 1080, 2400),
        )
        assertEquals(
            CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL,
            defaultCarLifeResolutionMode(model),
        )
    }

    @Test fun followOutputButIgnoreMinorResize() {
        assertTrue(needsCanvasChange(848 to 480, 1376 to 980))
        assertTrue(needsCanvasChange(1376 to 980, 1854 to 944))
        assertFalse(needsCanvasChange(1854 to 944, 1854 to 934))
        assertFalse(needsCanvasChange(1920 to 1080, 1280 to 720))
        assertTrue(needsCanvasChange(848 to 480, 1920 to 1080))
        assertFalse(needsCanvasChange(1600 to 700, 1600 to 700))
    }
}
