package com.example.carwithin.feature.projection

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.theme.Background
import com.example.carwithin.core.designsystem.theme.Disabled
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.Surface as SurfaceColor
import com.example.carwithin.core.designsystem.theme.ToastBackground
import com.example.carwithin.core.designsystem.theme.ToastText
import com.example.carwithin.feature.projection.navigation.NavigationState
import com.example.carwithin.feature.projection.navigation.Screen
import com.example.carwithin.feature.projection.navigation.TAB_SCREENS
import com.example.carwithin.feature.projection.navigation.isOnboarding
import com.example.carwithin.feature.projection.navigation.isTab
import com.example.carwithin.feature.projection.ui.AboutScreen
import com.example.carwithin.feature.projection.ui.ComponentsScreen
import com.example.carwithin.feature.projection.ui.ConnectionScreen
import com.example.carwithin.feature.projection.ui.ConsoleScreen
import com.example.carwithin.feature.projection.ui.FullscreenOverlay
import com.example.carwithin.feature.projection.ui.FullscreenScreen
import com.example.carwithin.feature.projection.ui.HomeScreen
import com.example.carwithin.feature.projection.ui.PermissionsScreen
import com.example.carwithin.feature.projection.ui.PreviewHost
import com.example.carwithin.feature.projection.ui.PreviewHostState
import com.example.carwithin.feature.projection.ui.ScanScreen
import com.example.carwithin.feature.projection.ui.SettingsScreen
import com.example.carwithin.feature.projection.ui.SoundScreen
import com.example.carwithin.feature.projection.ui.VehicleNameScreen
import com.example.carwithin.feature.projection.ui.WelcomeScreen
import kotlinx.coroutines.delay

@Composable
fun ProjectionApp(
    viewModel: ProjectionViewModel,
    windowEffects: ProjectionWindowEffects = NoOpProjectionWindowEffects,
) {
    val ui by viewModel.uiState.collectAsState()
    val navigation by viewModel.navigation.collectAsState()
    val actions: ProjectionActions = viewModel
    val page = navigation.current
    val previewHost = remember { PreviewHostState() }

    val inFullscreen = ui.bound && (page == Screen.Fullscreen || ui.floatingPreview)
    val previewVisible = inFullscreen ||
        (page == Screen.Console && ui.bound && ui.session.carLifeRunning && ui.session.pictureReady)
    val preserveVirtualIme = previewVisible && ui.fullAmapEnabled
    val immersiveFullscreen = page == Screen.Fullscreen && ui.bound && !ui.floatingPreview
    val fullscreenLandscape = page == Screen.Fullscreen && !ui.floatingPreview && ui.bound &&
        ui.session.width >= ui.session.height

    var toastText by remember { mutableStateOf("") }
    var toastVisible by remember { mutableStateOf(false) }
    var toastTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            if (effect is ProjectionUiEffect.ShowToast) {
                toastText = effect.text
                toastVisible = true
                toastTick++
            }
        }
    }
    LaunchedEffect(toastTick) {
        if (!toastVisible) return@LaunchedEffect
        delay(1_800)
        toastVisible = false
    }

    BackHandler(enabled = page != Screen.Home) {
        if (page == Screen.Welcome) actions.skipOnboarding() else actions.back()
    }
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

    Box(
        Modifier.fillMaxSize().background(Background)
            .onGloballyPositioned { previewHost.updateRootOrigin(it.positionInRoot()) },
    ) {
        if (inFullscreen) {
            FullscreenScreen(ui, actions, previewHost)
        } else if (page.isOnboarding()) {
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxSize().clipToBounds(),
                transitionSpec = { pageTransition(navigation) },
                label = "onboarding transition",
            ) { visiblePage ->
                ScreenContent(visiblePage, ui, actions, navigation, showLiveSurface = false, previewHost = previewHost)
            }
        } else {
            Scaffold(
                containerColor = Background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (page.isTab()) {
                        BottomBar(page, actions)
                    }
                },
            ) { padding ->
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.fillMaxSize().padding(padding).clipToBounds(),
                    transitionSpec = { pageTransition(navigation) },
                    label = "page transition",
                ) { visiblePage ->
                    ScreenContent(
                        visiblePage,
                        ui,
                        actions,
                        navigation,
                        showLiveSurface = visiblePage == page && visiblePage == Screen.Console,
                        previewHost = previewHost,
                    )
                }
            }
        }

        // Shared PreviewView stays composed at the root so its Surface and decoder survive page changes.
        PreviewHost(previewHost, actions)
        if (immersiveFullscreen) {
            FullscreenOverlay(ui, actions)
        }

        if (!inFullscreen) {
            AnimatedVisibility(
                visible = toastVisible,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp)
                    .then(
                        if (page.isTab()) Modifier.padding(bottom = 96.dp)
                        else Modifier.navigationBarsPadding().padding(bottom = 32.dp)
                    ),
                enter = fadeIn(tween(250)) + slideInVertically(tween(250)) { it / 2 },
                exit = fadeOut(tween(200)),
                label = "toast",
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = ToastBackground,
                    contentColor = ToastText,
                ) {
                    Text(
                        toastText,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}

private fun pageTransition(navigation: NavigationState): ContentTransform {
    val direction = navigation.direction
    if (direction == 0) return fadeIn(tween(180)) togetherWith fadeOut(tween(120))
    // 明确的整页水平推入/推出；关闭默认 SizeTransform，避免切页时底栏出现/消失导致内容区域尺寸变化，
    // 使水平滑动在纵向上产生偏移而看起来像斜向/左上方切入。
    return ContentTransform(
        targetContentEnter = slideInHorizontally(
            animationSpec = tween(280, easing = FastOutSlowInEasing),
            initialOffsetX = { width -> direction * width },
        ) + fadeIn(tween(200)),
        initialContentExit = slideOutHorizontally(
            animationSpec = tween(240, easing = FastOutSlowInEasing),
            targetOffsetX = { width -> -direction * width / 3 },
        ) + fadeOut(tween(140)),
        sizeTransform = null,
    )
}

@Composable
private fun ScreenContent(
    page: Screen,
    ui: ProjectionUiState,
    actions: ProjectionActions,
    navigation: NavigationState,
    showLiveSurface: Boolean,
    previewHost: PreviewHostState,
) {
    when (page) {
        Screen.Home -> HomeScreen(ui, actions)
        Screen.Console -> ConsoleScreen(ui, actions, showLiveSurface, previewHost)
        Screen.Settings -> SettingsScreen(ui, actions)
        Screen.Welcome -> WelcomeScreen(actions)
        Screen.Permissions -> PermissionsScreen(ui, actions, navigation.onboardingManagement)
        Screen.Components -> ComponentsScreen(ui, actions, navigation.onboardingManagement)
        Screen.Connection -> ConnectionScreen(ui, actions)
        Screen.Scan -> ScanScreen(ui, actions)
        Screen.VehicleName -> VehicleNameScreen(ui, actions)
        Screen.Sound -> SoundScreen(actions)
        Screen.About -> AboutScreen(ui, actions)
        Screen.Fullscreen -> Unit
    }
}

@Composable
private fun BottomBar(page: Screen, actions: ProjectionActions) {
    Column {
        HorizontalDivider(color = Outline, thickness = 1.dp)
        NavigationBar(
            containerColor = SurfaceColor.copy(alpha = 0.96f),
            tonalElevation = 0.dp,
        ) {
            TAB_SCREENS.forEach { tab ->
                val selected = tab == page
                NavigationBarItem(
                    selected = selected,
                    onClick = { actions.selectTab(tab) },
                    icon = { Icon(tabIcon(tab), contentDescription = tabLabel(tab)) },
                    label = { Text(tabLabel(tab)) },
                    alwaysShowLabel = true,
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Primary,
                        selectedTextColor = Primary,
                        indicatorColor = Primary.copy(alpha = 0.16f),
                        unselectedIconColor = OnSurfaceVariant,
                        unselectedTextColor = OnSurfaceVariant,
                        disabledIconColor = Disabled,
                        disabledTextColor = Disabled,
                    ),
                )
            }
        }
    }
}

@Composable
private fun tabIcon(tab: Screen): ImageVector = when (tab) {
    Screen.Home -> Icons.Outlined.Home
    Screen.Console -> ImageVector.vectorResource(DesignR.drawable.ic_console)
    else -> Icons.Outlined.Settings
}

private fun tabLabel(tab: Screen): String = when (tab) {
    Screen.Home -> "主页"
    Screen.Console -> "控制台"
    Screen.Settings -> "设置"
    else -> ""
}
