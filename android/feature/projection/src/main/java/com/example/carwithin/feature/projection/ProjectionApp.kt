package com.example.carwithin.feature.projection

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.InfoDialogView
import com.example.carwithin.core.designsystem.component.NavigationButton
import com.example.carwithin.feature.projection.navigation.Screen
import com.example.carwithin.feature.projection.navigation.depth
import com.example.carwithin.feature.projection.ui.AboutScreen
import com.example.carwithin.feature.projection.ui.DiagnosticsScreen
import com.example.carwithin.feature.projection.ui.FullscreenScreen
import com.example.carwithin.feature.projection.ui.HomeScreen
import com.example.carwithin.feature.projection.ui.OutputScreen
import com.example.carwithin.feature.projection.ui.SettingsScreen
import com.example.carwithin.feature.projection.ui.SoundScreen
import com.example.carwithin.feature.projection.ui.VehicleNameScreen

@Composable
fun ProjectionApp(
    viewModel: ProjectionViewModel,
    windowEffects: ProjectionWindowEffects = NoOpProjectionWindowEffects,
) {
    val ui by viewModel.uiState.collectAsState()
    val navigation by viewModel.navigation.collectAsState()
    val actions: ProjectionActions = viewModel
    var infoDialog by remember { mutableStateOf<InfoDialog?>(null) }
    val page = navigation.current

    val inFullscreen = ui.bound && (page == Screen.Fullscreen || ui.floatingPreview)
    val previewVisible = inFullscreen ||
        (page == Screen.Home && ui.bound && ui.session.carLifeRunning && ui.session.pictureReady)
    val preserveVirtualIme = previewVisible && ui.fullAmapEnabled && infoDialog == null
    val immersiveFullscreen = page == Screen.Fullscreen && ui.bound && !ui.floatingPreview
    val fullscreenLandscape = page == Screen.Fullscreen && !ui.floatingPreview && ui.bound &&
        ui.session.width >= ui.session.height

    BackHandler(page != Screen.Home) { actions.back() }
    DisposableEffect(preserveVirtualIme) {
        windowEffects.updatePreviewImeProtection(preserveVirtualIme)
        onDispose { if (preserveVirtualIme) windowEffects.updatePreviewImeProtection(false) }
    }
    DisposableEffect(immersiveFullscreen) {
        windowEffects.updateImmersiveFullscreen(immersiveFullscreen)
        onDispose { if (immersiveFullscreen) windowEffects.updateImmersiveFullscreen(false) }
    }
    DisposableEffect(fullscreenLandscape) {
        windowEffects.updateOrientation(fullscreenLandscape)
        onDispose { windowEffects.updateOrientation(false) }
    }

    if (inFullscreen) {
        FullscreenScreen(ui, actions)
    } else {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                Box(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding().heightIn(min = 58.dp).padding(horizontal = 16.dp)
                ) {
                    val title = when (page) {
                        Screen.Home -> "CarWithin"
                        Screen.Settings -> "设置"
                        Screen.Output -> "输出设置"
                        Screen.VehicleName -> "车辆名称"
                        Screen.Sound -> "声音"
                        Screen.About -> "关于"
                        Screen.Diagnostics -> "诊断与实验"
                        Screen.Fullscreen -> "CarLife"
                    }
                    Text(
                        title,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (page != Screen.Home && page != Screen.Settings) {
                        NavigationButton(
                            Icons.AutoMirrored.Outlined.ArrowBack, "返回",
                            Modifier.align(Alignment.CenterStart), onClick = { actions.back() },
                        )
                    }
                    when (page) {
                        Screen.Home -> NavigationButton(
                            Icons.Outlined.Settings, "设置",
                            Modifier.align(Alignment.CenterEnd),
                        ) { actions.openSettings() }
                        Screen.Settings -> NavigationButton(
                            Icons.Outlined.Check, "完成",
                            Modifier.align(Alignment.CenterEnd), primary = true, onClick = { actions.back() },
                        )
                        else -> Unit
                    }
                }
            },
        ) { padding ->
            val pageState = rememberSaveableStateHolder()
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize().padding(padding).clipToBounds(),
                transitionSpec = {
                    val direction = if (
                        targetState.depth(navigation.outputParent) >= initialState.depth(navigation.outputParent)
                    ) 1 else -1
                    (slideInHorizontally(tween(250, easing = FastOutSlowInEasing)) { direction * it / 5 } +
                        fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -direction * it / 7 } +
                            fadeOut(tween(140)))
                },
                label = "CarWithin page transition",
            ) { visiblePage ->
                pageState.SaveableStateProvider(visiblePage.key) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        when (visiblePage) {
                            Screen.Home -> {
                                if (!ui.bound) {
                                    Text("正在启动投屏服务…")
                                } else {
                                    HomeScreen(ui, actions, showLiveSurface = visiblePage == page)
                                }
                            }
                            Screen.Output -> if (ui.bound) OutputScreen(ui, actions)
                            Screen.VehicleName -> if (ui.bound) VehicleNameScreen(ui, actions)
                            Screen.Sound -> SoundScreen()
                            Screen.Settings -> SettingsScreen(ui, actions) { infoDialog = it }
                            Screen.About -> AboutScreen(ui, actions) { infoDialog = it }
                            Screen.Diagnostics -> DiagnosticsScreen(ui, actions)
                            Screen.Fullscreen -> Unit
                        }
                    }
                }
            }
        }
    }
    infoDialog?.let { dialog ->
        InfoDialogView(dialog) { infoDialog = null }
    }
}
