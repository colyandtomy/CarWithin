package com.example.carwithin.feature.projection.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.FullscreenDrawerAction
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun FullscreenScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val floatingPreview = ui.floatingPreview
    val immersive = ui.bound && !floatingPreview
    var menuOpen by remember { mutableStateOf(false) }
    // 0 = drawer fully hidden, 1 = fully open. Dragging snaps this value so the drawer follows the finger;
    // releasing animates it to the nearest settled state.
    val drawerProgress = remember { Animatable(0f) }
    val drawerScope = rememberCoroutineScope()
    fun setMenuOpen(open: Boolean, animate: Boolean = true) {
        menuOpen = open
        drawerScope.launch {
            if (animate) {
                drawerProgress.animateTo(
                    if (open) 1f else 0f,
                    tween(if (open) 220 else 180, easing = FastOutSlowInEasing),
                )
            } else {
                drawerProgress.snapTo(if (open) 1f else 0f)
            }
        }
    }
    var menuHint by remember { mutableStateOf(false) }
    LaunchedEffect(immersive) {
        if (!immersive) {
            setMenuOpen(false, animate = false)
            menuHint = false
            return@LaunchedEffect
        }
        if (!ui.environment.fullscreenDrawerHintSeen) {
            actions.markFullscreenHintSeen()
            menuHint = true
            delay(3_200)
            menuHint = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(UiColor(0xFF030819))) {
        val videoRatio = state.width.toFloat() / state.height.coerceAtLeast(1)
        val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else videoRatio
        val fit = if (containerRatio > videoRatio) {
            Modifier.fillMaxHeight().aspectRatio(videoRatio, matchHeightConstraintsFirst = true)
        } else {
            Modifier.fillMaxWidth().aspectRatio(videoRatio)
        }
        Box(fit.align(Alignment.Center)) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { PreviewView(it, actions) })
        }
        if (!floatingPreview) {
            val drawerWidth = (maxWidth * 0.38f).coerceAtMost(360.dp)
                .coerceAtLeast(minOf(280.dp, maxWidth * 0.86f))
            val density = LocalDensity.current
            val drawerWidthPx = with(density) { drawerWidth.toPx() }
            val openThreshold = with(density) { 24.dp.toPx() }
            val closeThreshold = with(density) { 48.dp.toPx() }
            // Invisible right-side band spanning the edge, system back strip and the 16:9 letterbox:
            // swipe left to open the drawer, including gestures that start right at the bezel.
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight(0.65f)
                    .width(72.dp)
                    .systemGestureExclusion()
                    .pointerInput(Unit) {
                        var drag = 0f
                        var startProgress = 0f
                        var snapJob: Job? = null
                        detectHorizontalDragGestures(
                            onDragStart = {
                                drag = 0f
                                startProgress = drawerProgress.value
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                drag += dragAmount
                                change.consume()
                                snapJob?.cancel()
                                snapJob = drawerScope.launch {
                                    drawerProgress.snapTo(
                                        (startProgress - drag / drawerWidthPx).coerceIn(0f, 1f),
                                    )
                                }
                            },
                            onDragEnd = {
                                snapJob?.cancel()
                                if (drag <= -openThreshold) {
                                    menuHint = false
                                    setMenuOpen(true)
                                } else {
                                    setMenuOpen(false)
                                }
                            },
                            onDragCancel = {
                                snapJob?.cancel()
                                setMenuOpen(false)
                            },
                        )
                    },
            )
            BackHandler(enabled = menuOpen) { setMenuOpen(false) }
            if (drawerProgress.value > 0f || menuOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = drawerProgress.value * 0.45f }
                        .background(UiColor.Black)
                        .pointerInput(Unit) { detectTapGestures { setMenuOpen(false) } },
                )
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(drawerWidth)
                    .offset {
                        IntOffset(
                            (drawerWidthPx * (1f - drawerProgress.value)).roundToInt(),
                            0,
                        )
                    }
                    .pointerInput(Unit) {
                        var drag = 0f
                        var startProgress = 1f
                        var snapJob: Job? = null
                        detectHorizontalDragGestures(
                            onDragStart = {
                                drag = 0f
                                startProgress = drawerProgress.value
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                drag += dragAmount
                                if (drag > 0f) change.consume()
                                snapJob?.cancel()
                                snapJob = drawerScope.launch {
                                    drawerProgress.snapTo(
                                        (startProgress - drag / drawerWidthPx).coerceIn(0f, 1f),
                                    )
                                }
                            },
                            onDragEnd = {
                                snapJob?.cancel()
                                setMenuOpen(drag < closeThreshold)
                            },
                            onDragCancel = {
                                snapJob?.cancel()
                                setMenuOpen(true)
                            },
                        )
                    },
            ) {
                // Offset (not graphicsLayer translation) keeps hit testing aligned with the visible drawer.
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(drawerWidth)
                        .systemGestureExclusion()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                    tonalElevation = 0.dp,
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(vertical = 8.dp),
                        ) {
                            CardLabel(
                                "全屏操作",
                                modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 6.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            FullscreenDrawerAction(
                                label = "退出全屏",
                                icon = ImageVector.vectorResource(DesignR.drawable.ic_fullscreen_exit),
                                onClick = {
                                    setMenuOpen(false)
                                    actions.back()
                                },
                            )
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                modifier = Modifier.padding(horizontal = 18.dp),
                            )
                            if (state.carLifeRunning && ui.hasPip) {
                                FullscreenDrawerAction(
                                    label = "悬浮窗",
                                    icon = ImageVector.vectorResource(DesignR.drawable.ic_pip),
                                    onClick = {
                                        setMenuOpen(false)
                                        actions.enterPictureInPicture()
                                    },
                                )
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(horizontal = 18.dp),
                                )
                            }
                            FullscreenDrawerAction(
                                label = "停止 CarLife",
                                icon = ImageVector.vectorResource(DesignR.drawable.ic_stop_carlife),
                                danger = true,
                                onClick = {
                                    setMenuOpen(false)
                                    actions.stopCarLife()
                                    actions.back()
                                },
                            )
                        }
                        // Grab handle inset on the drawer's left inner edge, vertically centered.
                        Box(
                            Modifier
                                .align(Alignment.CenterStart)
                                .width(14.dp)
                                .height(88.dp)
                                .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier
                                    .size(width = 4.dp, height = 40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = menuHint,
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 28.dp),
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(300)),
                label = "CarLife fullscreen hint",
            ) {
                Text(
                    "从屏幕右侧稍向内向左滑，打开全屏菜单",
                    modifier = Modifier
                        .background(UiColor.Black.copy(alpha = 0.74f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    color = UiColor.White,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}
