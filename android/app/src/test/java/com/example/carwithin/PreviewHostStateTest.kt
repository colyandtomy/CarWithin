package com.example.carwithin

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewHostStateTest {
    @Test
    fun detachHidesPreviewWithoutReplacingSlotAndRegisterAppliesKindViewport() {
        val host = PreviewHostState()
        val homeViewport = Rect(0f, 120f, 1080f, 2200f)
        val homeBounds = Rect(40f, 300f, 1040f, 600f)
        val homeToken = Any()

        host.updateHomeViewport(homeViewport)
        host.register(
            PreviewSlot(
                token = homeToken,
                kind = PreviewSlotKind.Home,
                bounds = homeBounds,
                radius = 14.dp,
                border = null,
                active = true,
                present = true,
                viewport = null,
            ),
        )

        val home = requireNotNull(host.slot)
        assertEquals(PreviewSlotKind.Home, home.kind)
        assertEquals(homeViewport, home.viewport)
        assertTrue(home.present)

        host.detach(homeToken)
        val detached = requireNotNull(host.slot)
        assertEquals(homeToken, detached.token)
        assertFalse(detached.present)
        assertFalse(detached.active)

        val fullscreenToken = Any()
        host.register(
            PreviewSlot(
                token = fullscreenToken,
                kind = PreviewSlotKind.Fullscreen,
                bounds = Rect(0f, 0f, 1080f, 2400f),
                radius = 0.dp,
                border = null,
                active = true,
                present = true,
                viewport = null,
            ),
        )

        val fullscreen = requireNotNull(host.slot)
        assertEquals(fullscreenToken, fullscreen.token)
        assertEquals(PreviewSlotKind.Fullscreen, fullscreen.kind)
        assertNull(fullscreen.viewport)
        assertTrue(fullscreen.present)
    }

    @Test
    fun staleTokenDetachDoesNotHideNewSlot() {
        val host = PreviewHostState()
        val oldToken = Any()
        val newToken = Any()
        val bounds = Rect(0f, 0f, 100f, 100f)

        host.register(PreviewSlot(oldToken, PreviewSlotKind.Home, bounds, 14.dp, null, true, true, null))
        host.register(PreviewSlot(newToken, PreviewSlotKind.Fullscreen, bounds, 0.dp, null, true, true, null))
        host.detach(oldToken)

        val slot = requireNotNull(host.slot)
        assertEquals(newToken, slot.token)
        assertTrue(slot.present)
    }
}
