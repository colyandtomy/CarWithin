package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.carwithin.feature.projection.ProjectionActions
import kotlin.math.roundToInt

enum class PreviewSlotKind { Console, Fullscreen }

/**
 * Geometry of the placeholder that currently hosts the live preview. The single [PreviewView] is
 * owned by [PreviewHost] at the app root so its Surface (and the MediaCodec attached to it) survives
 * navigation between the console card and fullscreen.
 */
data class PreviewSlot(
    val token: Any,
    val kind: PreviewSlotKind,
    val bounds: Rect,
    val radius: Dp,
    val border: Color?,
    val active: Boolean,
    val present: Boolean,
    val viewport: Rect?,
)

@Stable
class PreviewHostState {
    var slot by mutableStateOf<PreviewSlot?>(null)
        private set
    var rootOrigin by mutableStateOf(Offset.Zero)
        private set
    var consoleViewport by mutableStateOf<Rect?>(null)
        private set

    fun register(slot: PreviewSlot) {
        this.slot = if (slot.kind == PreviewSlotKind.Console) {
            slot.copy(viewport = consoleViewport)
        } else {
            slot
        }
    }

    /** Placeholder still composed but should not sit above content (e.g. waiting for first frame). */
    fun detach(token: Any) {
        val current = slot ?: return
        if (current.token !== token) return
        slot = current.copy(active = false, present = false)
    }

    fun updateRootOrigin(origin: Offset) {
        if (rootOrigin != origin) rootOrigin = origin
    }

    fun updateConsoleViewport(rect: Rect?) {
        consoleViewport = rect
        val current = slot ?: return
        if (current.kind == PreviewSlotKind.Console) slot = current.copy(viewport = rect)
    }
}

/** Placeholder that reserves the on-screen area for the shared preview and reports its geometry. */
@Composable
fun PreviewSlotBox(
    host: PreviewHostState,
    kind: PreviewSlotKind,
    active: Boolean,
    radius: Dp,
    border: Color?,
    modifier: Modifier = Modifier,
) {
    val token = remember { Any() }
    var bounds by remember { mutableStateOf<Rect?>(null) }

    DisposableEffect(token) {
        onDispose { host.detach(token) }
    }
    Box(
        modifier.onGloballyPositioned { coordinates ->
            val topLeft = coordinates.positionInRoot()
            val next = Rect(
                topLeft.x,
                topLeft.y,
                topLeft.x + coordinates.size.width,
                topLeft.y + coordinates.size.height,
            )
            if (next != bounds) bounds = next
        },
    )
    val currentBounds = bounds
    SideEffect {
        val rect = currentBounds ?: return@SideEffect
        host.register(
            PreviewSlot(
                token = token,
                kind = kind,
                bounds = rect,
                radius = radius,
                border = border,
                active = active,
                present = true,
                viewport = null,
            ),
        )
    }
}

/** Root-level overlay holding the only live PreviewView instance for the whole projection UI. */
@Composable
fun PreviewHost(host: PreviewHostState, actions: ProjectionActions) {
    val slot = host.slot ?: return
    val density = LocalDensity.current
    val rootOrigin = host.rootOrigin
    val bounds = slot.bounds
    val onScreen = slot.present
    val x = if (onScreen) (bounds.left - rootOrigin.x).roundToInt() else OFFSCREEN_OFFSET
    val y = if (onScreen) (bounds.top - rootOrigin.y).roundToInt() else OFFSCREEN_OFFSET
    val width = with(density) { bounds.width.toDp() }
    val height = with(density) { bounds.height.toDp() }
    val radius = RoundedCornerShape(slot.radius)

    val localClip = slot.viewport?.let { viewport ->
        val visible = viewport.intersect(bounds)
        when {
            visible.width <= 0f || visible.height <= 0f -> Rect.Zero
            visible == bounds -> null
            else -> visible.translate(-bounds.left, -bounds.top)
        }
    }

    var modifier = Modifier
        .zIndex(if (slot.active) 0f else -1f)
        .offset { IntOffset(x, y) }
        .size(width, height)
    if (localClip != null) modifier = modifier.clip(RectClipShape(localClip))
    modifier = modifier.clip(radius)
    slot.border?.let { border ->
        modifier = modifier.border(1.dp, border, radius)
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { PreviewView(it, actions) },
        )
    }
}

private const val OFFSCREEN_OFFSET = -10_000

/** Clips the preview to the visible console scroll viewport when the placeholder is scrolled. */
private class RectClipShape(private val localRect: Rect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (localRect.width <= 0f || localRect.height <= 0f) {
            Outline.Rectangle(Rect.Zero)
        } else {
            Outline.Rectangle(localRect)
        }
}
