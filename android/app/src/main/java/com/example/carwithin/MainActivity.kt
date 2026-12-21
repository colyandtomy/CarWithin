package com.example.carwithin

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Rational
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewConfiguration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.example.carwithin.ui.theme.CarWithinTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private var projection by mutableStateOf<ProjectionService?>(null)
    private var wifiPermissionDenied by mutableStateOf(false)
    private var inspectOnly = false
    private var bound = false
    private var resumed by mutableStateOf(false)
    private var floatingPreview by mutableStateOf(false)
    private var honorAdapterNeedsHost by mutableStateOf(false)
    private val navigationPreferences by lazy { getSharedPreferences("android_navigation", MODE_PRIVATE) }
    private var fullAmapEnabled by mutableStateOf(false)
    private var unrestricted by mutableStateOf(true)
    private var immersiveFullscreen by mutableStateOf(false)
    private var cutoutModeBeforeImmersive: Int? = null

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        floatingPreview = isInPictureInPictureMode
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Re-hide bars after a dialog, notification shade, or PiP return gives the window focus back.
        if (hasFocus && immersiveFullscreen) applyImmersiveWindow(true)
    }

    private fun updateImmersiveFullscreen(enabled: Boolean) {
        if (immersiveFullscreen == enabled) return
        immersiveFullscreen = enabled
        applyImmersiveWindow(enabled)
    }

    private fun applyImmersiveWindow(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (cutoutModeBeforeImmersive == null) cutoutModeBeforeImmersive = window.attributes.layoutInDisplayCutoutMode
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                if (window.attributes.layoutInDisplayCutoutMode != mode) {
                    window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
                }
            }
            // Sticky immersive: edge swipe transiently reveals bars, then they auto-hide.
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            controller.show(WindowInsetsCompat.Type.systemBars())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                cutoutModeBeforeImmersive?.let { mode ->
                    window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
                }
            }
            cutoutModeBeforeImmersive = null
        }
    }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            projection = (binder as ProjectionService.LocalBinder).service
            runCarLifeShortcut()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            projection = null
        }
    }
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasWifiPermission()) {
            wifiPermissionDenied = false
            if (inspectOnly) projection?.inspectConnections() else projection?.scan()
        } else {
            projection?.record("请授予附近 Wi-Fi 设备或精确位置权限，然后重新扫描")
            wifiPermissionDenied = true
        }
    }
    private val instrumentHotspotPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            projection?.state?.value?.model?.usesNamedAp == true) {
            projection?.inspectConnections()
        }
    }

    private val hostPreferences by lazy { getPreferences(MODE_PRIVATE) }
    private var preferredHost by mutableStateOf<LocalCarLifeHost?>(null)
    private var installedHosts by mutableStateOf(emptyList<LocalCarLifeHost>())
    private val selectedHost: LocalCarLifeHost?
        get() = LocalCarLifeHost.resolve(preferredHost, installedHosts)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fullAmapEnabled = Build.VERSION.SDK_INT >= 29 && navigationPreferences.getBoolean("full_amap", false)
        enableEdgeToEdge()
        val savedHost = hostPreferences.getString("carlife_host", null)
        preferredHost = LocalCarLifeHost.entries.firstOrNull { it.name == savedHost }
        bound = bindService(Intent(this, ProjectionService::class.java), connection, Context.BIND_AUTO_CREATE)
        setContent { CarWithinTheme { Interface() } }
        CarLifeShortcut.publish(this)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        unrestricted = isUnrestricted()
        installedHosts = LocalCarLifeHost.installed(this)
        honorAdapterNeedsHost = LocalCarLifeHost.honorAdapterNeedsSeparateHost { name ->
            runCatching { packageManager.getPackageInfo(name, 0) }.isSuccess
        }
        runCarLifeShortcut()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCarLifeShortcut()
    }

    private fun runCarLifeShortcut() {
        val service = projection ?: return
        if (!resumed) return
        when (CarLifeShortcut.consume(intent)) {
            CarLifeShortcut.START -> startLocalCarLife(service)
            CarLifeShortcut.STOP -> service.stopCarLife()
            null -> Unit
        }
    }

    private fun startLocalCarLife(service: ProjectionService) {
        val host = selectedHost
        if (!service.startCarLife(withInstrument = true, canReconnect = hasWifiPermission(), host = host)) return
        service.setFullAmapPending(fullAmapEnabled)
        if (fullAmapEnabled && !unrestricted) service.record("省电策略未设为无限制，锁屏后 CarLife 会断流")
        if (host == LocalCarLifeHost.XIAOMI && fullAmapEnabled) warmUpAmapForXiaomi()
        if (host == null) service.record("请手动打开系统车联组件或独立百度 CarLife+")
        else host.launch(this, service::record)
    }

    override fun onPause() {
        resumed = false
        super.onPause()
    }

    private enum class Page { HOME, SETTINGS, OUTPUT, VEHICLE_NAME, SOUND, ABOUT, DIAGNOSTICS, FULLSCREEN }

    @Composable
    private fun Interface() {
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        var outputParent by rememberSaveable { mutableStateOf(Page.HOME) }
        fun showOutput(parent: Page) {
            outputParent = parent
            page = Page.OUTPUT
        }
        fun depth(destination: Page) = when (destination) {
            Page.HOME -> 0
            Page.OUTPUT -> if (outputParent == Page.SETTINGS) 2 else 1
            Page.SETTINGS, Page.FULLSCREEN -> 1
            Page.ABOUT, Page.DIAGNOSTICS, Page.VEHICLE_NAME, Page.SOUND -> 2
        }
        var fullscreenMenuOpen by remember { mutableStateOf(false) }
        // 0 = drawer fully hidden, 1 = fully open. Dragging snaps this value so the drawer follows the finger;
        // releasing animates it to the nearest settled state.
        val fullscreenDrawerProgress = remember { Animatable(0f) }
        val fullscreenDrawerScope = rememberCoroutineScope()
        fun setFullscreenMenuOpen(open: Boolean, animate: Boolean = true) {
            fullscreenMenuOpen = open
            fullscreenDrawerScope.launch {
                if (animate) {
                    fullscreenDrawerProgress.animateTo(
                        if (open) 1f else 0f,
                        tween(if (open) 220 else 180, easing = FastOutSlowInEasing),
                    )
                } else {
                    fullscreenDrawerProgress.snapTo(if (open) 1f else 0f)
                }
            }
        }
        var fullscreenMenuHint by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf<InfoDialog?>(null) }
        val service = projection
        val state = service?.state?.collectAsState()?.value ?: ProjectionState()
        val pageState = rememberSaveableStateHolder()
        LaunchedEffect(resumed, state.pictureReady, state.fullAmapPending) {
            if (resumed && state.pictureReady && state.fullAmapPending && service != null) {
                // The car host can still bring its default navigation to the front after the first video frame.
                delay(2_500)
                service.setFullAmapPending(false)
                openFullAmap(service, state.width, state.height)
            }
        }
        val idle = service != null && !state.carLifeRunning && !state.outputRunning && !state.connecting
        fun back() {
            page = when (page) {
                Page.ABOUT, Page.DIAGNOSTICS, Page.VEHICLE_NAME, Page.SOUND -> Page.SETTINGS
                Page.OUTPUT -> outputParent
                else -> Page.HOME
            }
        }
        BackHandler(page != Page.HOME) { back() }
        val inFullscreen = (page == Page.FULLSCREEN || floatingPreview) && service != null
        val previewVisible = inFullscreen ||
            (page == Page.HOME && service != null && state.carLifeRunning && state.pictureReady)
        val hasModal = result != null
        val preserveVirtualIme = previewVisible && fullAmapEnabled && !hasModal
        // Keep Back/gesture input deliverable while the preview's input method belongs to the virtual display.
        val previewFocusFlag = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
        DisposableEffect(preserveVirtualIme, previewFocusFlag) {
            if (preserveVirtualIme) window.addFlags(previewFocusFlag)
            onDispose {
                if (preserveVirtualIme) window.clearFlags(previewFocusFlag)
            }
        }
        val immersiveFullscreen = page == Page.FULLSCREEN && service != null && !floatingPreview
        DisposableEffect(immersiveFullscreen) {
            updateImmersiveFullscreen(immersiveFullscreen)
            onDispose { if (immersiveFullscreen) updateImmersiveFullscreen(false) }
        }
        LaunchedEffect(immersiveFullscreen) {
            if (!immersiveFullscreen) {
                setFullscreenMenuOpen(false, animate = false)
                fullscreenMenuHint = false
                return@LaunchedEffect
            }
            if (!navigationPreferences.getBoolean("fullscreen_drawer_hint_seen_v2", false)) {
                navigationPreferences.edit().putBoolean("fullscreen_drawer_hint_seen_v2", true).apply()
                fullscreenMenuHint = true
                delay(3_200)
                fullscreenMenuHint = false
            }
        }
        val fullscreenLandscape = page == Page.FULLSCREEN && !floatingPreview && service != null && state.width >= state.height
        DisposableEffect(fullscreenLandscape) {
            requestedOrientation = if (fullscreenLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            onDispose {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        if (inFullscreen) {
            BoxWithConstraints(Modifier.fillMaxSize().background(UiColor(0xFF030819))) {
                val videoRatio = state.width.toFloat() / state.height.coerceAtLeast(1)
                val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else videoRatio
                val fit = if (containerRatio > videoRatio) {
                    Modifier.fillMaxHeight().aspectRatio(videoRatio, matchHeightConstraintsFirst = true)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(videoRatio)
                }
                Box(fit.align(Alignment.Center)) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView(it, service) })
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
                                        startProgress = fullscreenDrawerProgress.value
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        drag += dragAmount
                                        change.consume()
                                        snapJob?.cancel()
                                        snapJob = fullscreenDrawerScope.launch {
                                            fullscreenDrawerProgress.snapTo(
                                                (startProgress - drag / drawerWidthPx).coerceIn(0f, 1f),
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        snapJob?.cancel()
                                        if (drag <= -openThreshold) {
                                            fullscreenMenuHint = false
                                            setFullscreenMenuOpen(true)
                                        } else {
                                            setFullscreenMenuOpen(false)
                                        }
                                    },
                                    onDragCancel = {
                                        snapJob?.cancel()
                                        setFullscreenMenuOpen(false)
                                    },
                                )
                            },
                    )
                    BackHandler(enabled = fullscreenMenuOpen) { setFullscreenMenuOpen(false) }
                    if (fullscreenDrawerProgress.value > 0f || fullscreenMenuOpen) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer { alpha = fullscreenDrawerProgress.value * 0.45f }
                                .background(UiColor.Black)
                                .pointerInput(Unit) { detectTapGestures { setFullscreenMenuOpen(false) } },
                        )
                    }
                    // Offset (not graphicsLayer translation) keeps hit testing aligned with the visible drawer.
                    Surface(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(drawerWidth)
                            .offset {
                                IntOffset(
                                    (drawerWidthPx * (1f - fullscreenDrawerProgress.value)).roundToInt(),
                                    0,
                                )
                            }
                            .systemGestureExclusion()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            )
                            .pointerInput(Unit) {
                                var drag = 0f
                                var startProgress = 1f
                                var snapJob: Job? = null
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        drag = 0f
                                        startProgress = fullscreenDrawerProgress.value
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        drag += dragAmount
                                        if (drag > 0f) change.consume()
                                        snapJob?.cancel()
                                        snapJob = fullscreenDrawerScope.launch {
                                            fullscreenDrawerProgress.snapTo(
                                                (startProgress - drag / drawerWidthPx).coerceIn(0f, 1f),
                                            )
                                        }
                                    },
                                    onDragEnd = {
                                        snapJob?.cancel()
                                        setFullscreenMenuOpen(drag < closeThreshold)
                                    },
                                    onDragCancel = {
                                        snapJob?.cancel()
                                        setFullscreenMenuOpen(true)
                                    },
                                )
                            },
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        shape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 12.dp,
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(vertical = 8.dp),
                        ) {
                            FullscreenDrawerAction("退出全屏") {
                                setFullscreenMenuOpen(false)
                                back()
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                modifier = Modifier.padding(horizontal = 16.dp))
                            if (state.carLifeRunning && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                                FullscreenDrawerAction("悬浮窗") {
                                    setFullscreenMenuOpen(false)
                                    openFloatingWindow(state)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            FullscreenDrawerAction("停止 CarLife", danger = true) {
                                setFullscreenMenuOpen(false)
                                service.stopCarLife()
                                back()
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = fullscreenMenuHint,
                        modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 28.dp),
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(300)),
                        label = "CarLife fullscreen hint",
                    ) {
                        Text("从屏幕右侧稍向内向左滑，打开全屏菜单",
                            modifier = Modifier
                                .background(UiColor.Black.copy(alpha = 0.74f), RoundedCornerShape(20.dp))
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            color = UiColor.White,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding().heightIn(min = 58.dp).padding(horizontal = 16.dp)) {
                        val title = when (page) {
                            Page.HOME -> "CarWithin"
                            Page.SETTINGS -> "设置"
                            Page.OUTPUT -> "输出设置"
                            Page.VEHICLE_NAME -> "车辆名称"
                            Page.SOUND -> "声音"
                            Page.ABOUT -> "关于"
                            Page.DIAGNOSTICS -> "诊断与实验"
                            Page.FULLSCREEN -> "CarLife"
                        }
                        Text(title, modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (page != Page.HOME && page != Page.SETTINGS) {
                            NavigationButton(Icons.AutoMirrored.Outlined.ArrowBack, "返回",
                                Modifier.align(Alignment.CenterStart), onClick = ::back)
                        }
                        when (page) {
                            Page.HOME -> NavigationButton(Icons.Outlined.Settings, "设置",
                                Modifier.align(Alignment.CenterEnd)) { page = Page.SETTINGS }
                            Page.SETTINGS -> NavigationButton(Icons.Outlined.Check, "完成",
                                Modifier.align(Alignment.CenterEnd), primary = true, onClick = ::back)
                            else -> Unit
                        }
                    }
                },
            ) { padding ->
                AnimatedContent(
                    targetState = page,
                    modifier = Modifier.fillMaxSize().padding(padding).clipToBounds(),
                    transitionSpec = {
                        val direction = if (depth(targetState) >= depth(initialState)) 1 else -1
                        (slideInHorizontally(tween(250, easing = FastOutSlowInEasing)) { direction * it / 5 } +
                            fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -direction * it / 7 } +
                                fadeOut(tween(140)))
                    },
                    label = "CarWithin page transition",
                ) { visiblePage ->
                    pageState.SaveableStateProvider(visiblePage.name) {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                        ) {
                            when (visiblePage) {
                                Page.HOME -> {
                                    if (service == null) Text("正在启动投屏服务…")
                                    else Home(service, state, { showOutput(Page.HOME) }, { page = Page.FULLSCREEN }, visiblePage == page)
                                }
                                Page.OUTPUT -> if (service != null) Output(service, state)
                                Page.VEHICLE_NAME -> if (service != null) VehicleName(service, state)
                                Page.SOUND -> SoundSettings()
                                Page.SETTINGS -> {
                                    Group("连接与输出") {
                                        Setting(Icons.AutoMirrored.Outlined.List, Orange, "使用说明") {
                                            result = InfoDialog("使用说明", state.model.usage)
                                        }
                                        Rule()
                                        Setting(Icons.Outlined.Settings, Blue, "Wi-Fi 与网络") {
                                            open("", android.provider.Settings.ACTION_WIFI_SETTINGS)
                                        }
                                        Rule()
                                        Setting(Icons.Outlined.Share, Indigo, "当前输出", state.model.title, enabled = false)
                                        Rule()
                                        Setting(Icons.Outlined.Build, Gray, "输出设置") { showOutput(Page.SETTINGS) }
                                    }
                                    Group("CarLife") {
                                        Box {
                                            var hostsExpanded by remember { mutableStateOf(false) }
                                            val hostLabel = if (preferredHost in installedHosts) selectedHost?.title
                                                else selectedHost?.let { "自动 · ${it.title}" } ?: "自动"
                                            Setting(Icons.Outlined.Build, Blue, "本机车联组件", hostLabel,
                                                enabled = !state.carLifeRunning, selector = true) { hostsExpanded = true }
                                            DropdownMenu(hostsExpanded, { hostsExpanded = false }) {
                                                (listOf(null) + installedHosts).forEach { host ->
                                                    DropdownMenuItem(text = { Text(host?.title ?: "自动") }, onClick = {
                                                        preferredHost = host
                                                        hostPreferences.edit().putString("carlife_host", host?.name).apply()
                                                        hostsExpanded = false
                                                    })
                                                }
                                            }
                                        }
                                        Rule()
                                        var expanded by remember { mutableStateOf(false) }
                                        Box {
                                            Setting(ImageVector.vectorResource(R.drawable.ic_frame_speed), Green, "画面", "${state.fps} FPS",
                                                enabled = idle, selector = true) { expanded = true }
                                            DropdownMenu(expanded, { expanded = false }) {
                                                carLifeFrameRates.forEach { fps ->
                                                    DropdownMenuItem(text = { Text("$fps FPS") }, onClick = {
                                                        service?.selectFps(fps)
                                                        expanded = false
                                                    })
                                                }
                                            }
                                        }
                                        Text("本机 CarLife 请求的帧率。仪表侧按协商结果接收画面。",
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Rule()
                                        Setting(Icons.Outlined.PlayArrow, Orange, "声音", "手机输出") { page = Page.SOUND }
                                        Rule()
                                        Setting(Icons.Outlined.Build, Blue, "车辆名称") { page = Page.VEHICLE_NAME }
                                    }
                                    if (Build.VERSION.SDK_INT >= 29) {
                                        Group("导航") {
                                            Setting(Icons.AutoMirrored.Outlined.ArrowForward, Blue, "高德完整地图", trailing = {
                                                Switch(fullAmapEnabled, onCheckedChange = { enabled ->
                                                    fullAmapEnabled = enabled
                                                    if (!enabled) projection?.setFullAmapPending(false)
                                                    navigationPreferences.edit().putBoolean("full_amap", enabled).apply()
                                                })
                                            })
                                            if (fullAmapEnabled) {
                                                Rule()
                                                var resolutionExpanded by remember { mutableStateOf(false) }
                                                Box {
                                                    val currentCanvas = service?.resolvedCanvasFor(state.resolutionMode, state.model)
                                                        ?: (state.resolvedCanvasWidth to state.resolvedCanvasHeight)
                                                    val resValue = when (state.resolutionMode) {
                                                        CarLifeResolutionMode.PHONE_PROPORTIONAL,
                                                        CarLifeResolutionMode.INSTRUMENT_SMOOTH,
                                                        CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL ->
                                                            "${state.resolutionMode.title}（${currentCanvas.first}×${currentCanvas.second}）"
                                                        else -> state.resolutionMode.title
                                                    }
                                                    Setting(Icons.Outlined.Build, Blue, "画布分辨率", resValue,
                                                        enabled = idle, selector = true) { resolutionExpanded = true }
                                                    DropdownMenu(resolutionExpanded, { resolutionExpanded = false }) {
                                                        CarLifeResolutionMode.entries.forEach { mode ->
                                                            val size = service?.resolvedCanvasFor(mode, state.model)
                                                            val label = when (mode) {
                                                                CarLifeResolutionMode.PHONE_PROPORTIONAL,
                                                                CarLifeResolutionMode.INSTRUMENT_SMOOTH,
                                                                CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL ->
                                                                    if (size != null) "${mode.title} · ${size.first}×${size.second}（${mode.note}）"
                                                                    else "${mode.title}（${mode.note}）"
                                                                else -> "${mode.title}（${mode.note}）"
                                                            }
                                                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                                                service?.selectResolutionMode(mode)
                                                                resolutionExpanded = false
                                                            })
                                                        }
                                                    }
                                                }
                                            }
                                            Rule()
                                            Setting(Icons.Outlined.CheckCircle, if (unrestricted) Green else Orange, "锁屏继续投屏",
                                                if (unrestricted) "已允许" else "去设置", external = !unrestricted) { openAppDetails() }
                                            Text("适用于 OPPO Car+ 与小米 CarWith。启动后在车机画面打开手机版高德；Car+ 点左栏图标可返回当前导航。" +
                                                "小米手机需把本应用「省电策略」设为「无限制」，否则锁屏几秒后系统会冻结本应用，画面停止。",
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Group("关于") {
                                        Setting(Icons.Outlined.Build, Indigo, "诊断与实验") { page = Page.DIAGNOSTICS }
                                        Rule()
                                        Setting(Icons.Outlined.Info, Blue, "关于", BuildConfig.VERSION_NAME) { page = Page.ABOUT }
                                    }
                                }
                                Page.ABOUT -> {
                                    Group {
                                        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Image(painterResource(R.drawable.carwithin_ios_icon), null,
                                                Modifier.size(76.dp).clip(RoundedCornerShape(16.dp)))
                                            Text("CarWithin", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                                            Text("版本 ${BuildConfig.VERSION_NAME}（${BuildConfig.VERSION_CODE}）",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("在 Android 手机上运行本机 CarLife，并把画面投送到光阳 H150 仪表。",
                                                modifier = Modifier.padding(top = 4.dp), textAlign = TextAlign.Center,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                style = MaterialTheme.typography.bodyMedium)
                                        }
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Group {
                                            Setting(Icons.Outlined.Share, Indigo, "GitHub 项目", external = true) {
                                                open("https://github.com/xmz28/CarWithin")
                                            }
                                        }
                                        Text("Copyright © 2026 xmz28", Modifier.padding(horizontal = 18.dp),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        TextButton(onClick = {
                                            val text = listOf("CarNine-LICENSE.txt", "CarNine-NOTICE.txt").joinToString("\n\n") { file ->
                                                assets.open("licenses/$file").bufferedReader().use { it.readText() }
                                            }
                                            result = InfoDialog("第三方许可", text)
                                        }) { Text("第三方许可") }
                                    }
                                }
                                Page.DIAGNOSTICS -> {
                                    Group("CarLife") {
                                        Setting(Icons.AutoMirrored.Outlined.ArrowForward, Blue, "仅连接 CarLife", enabled = !state.carLifeRunning && service != null) {
                                            service?.startCarLife()
                                        }
                                    }
                                    Group("连接日志") {
                                        if (state.logs.isEmpty()) Text("暂无日志", Modifier.padding(16.dp))
                                        else state.logs.forEach { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                                            style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                                Page.FULLSCREEN -> Unit
                            }
                        }
                    }
                }
            }
        }
        result?.let { detail ->
            AlertDialog(
                onDismissRequest = { result = null },
                title = { Text(detail.title) },
                text = {
                    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(detail.message)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { result = null }) { Text("完成") }
                },
            )
        }
    }

    private data class InfoDialog(
        val title: String,
        val message: String,
    )

    @Composable
    private fun SoundSettings() {
        Group {
            Setting(Icons.Outlined.PlayArrow, Orange, "由手机输出",
                subtitle = "使用系统当前的声音设备，可通过车机蓝牙播放。",
                chevron = false, trailing = { OutputSelectionMark(true) })
        }
        Text("CarLife 媒体的声音由手机输出；导航提示同样使用手机音频路由。",
            modifier = Modifier.padding(horizontal = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall)
    }

    private fun openFloatingWindow(state: ProjectionState) {
        val ratio = (state.width.toFloat() / state.height.coerceAtLeast(1)).coerceIn(0.5f, 2.3f)
        enterPictureInPictureMode(PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000)).build())
    }

    @Composable
    private fun Home(
        service: ProjectionService, state: ProjectionState, showOutput: () -> Unit, fullScreen: () -> Unit, showLiveSurface: Boolean,
    ) {
        val colors = MaterialTheme.colorScheme
        Group {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(ImageVector.vectorResource(R.drawable.ic_output_screen), null, tint = colors.primary,
                        modifier = Modifier.size(32.dp))
                    Column(Modifier.weight(1f)) {
                        Text("本机 CarLife", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("版本 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
                Text("可先启动并在手机预览。仪表投屏还需连接车辆，当前方式为 " + state.model.connectionMethod + "。",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Surface(color = colors.primaryContainer, contentColor = colors.onPrimaryContainer,
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(colors.primary, CircleShape))
                        Text(
                            when {
                                state.carLifeRunning -> state.source
                                selectedHost != null -> selectedHost?.title.orEmpty()
                                LocalCarLifeHost.HONOR in installedHosts -> "请在设置中选择荣耀车联（实验）"
                                honorAdapterNeedsHost -> "荣耀内置转换盒不支持同机连接"
                                else -> "需要兼容车联组件"
                            },
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (!state.carLifeRunning && selectedHost == null && honorAdapterNeedsHost) {
                    Text(
                        if (LocalCarLifeHost.HONOR in installedHosts) "可手动选择荣耀车联，也可安装独立百度 CarLife+。"
                        else "请在荣耀应用市场安装独立百度 CarLife+（包名 com.baidu.carlife），再返回重试。",
                        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text("当前输出：${state.model.title}",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant)
                Button(
                    onClick = {
                        if (state.carLifeRunning) service.stopCarLife()
                        else startLocalCarLife(service)
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(15.dp),
                ) {
                    Icon(if (state.carLifeRunning) ImageVector.vectorResource(R.drawable.ic_stop_screen)
                        else Icons.Outlined.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.carLifeRunning) "停止 CarLife" else "启动本机 CarLife", textAlign = TextAlign.Center)
                }
                if (fullAmapEnabled && state.carLifeRunning) {
                    // The car host may bring its own desktop back; this returns to the phone map without ending guidance.
                    FilledTonalButton(
                        onClick = { lifecycleScope.launch { openFullAmap(service, state.width, state.height, resumeExisting = true) } },
                        enabled = state.pictureReady,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(15.dp),
                    ) { Text("在车机画面打开高德完整地图") }
                    if (selectedHost == LocalCarLifeHost.XIAOMI) {
                        Text("若导航无语音或没有退出键，请在 CarWith 中将其他地图排在高德前面。无法打开时，先在手机上启动一次高德再试。",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!unrestricted) {
                        TextButton(onClick = ::openAppDetails, modifier = Modifier.fillMaxWidth()) {
                            Text("锁屏会断流 · 把省电策略设为「无限制」", color = Orange)
                        }
                    }
                }
            }
        }
        Group {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(state.vehicleLabel.ifBlank { state.model.title },
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                InstrumentStatus(state, onHome = true)
                FilledTonalButton(onClick = showOutput, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (state.connected) "连接设置与测试" else "连接设置")
                }
            }
        }
        if (state.carLifeRunning && showLiveSurface) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(state.width.toFloat() / state.height)
                    .clip(RoundedCornerShape(14.dp)).background(UiColor(0xFF080F24))) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { previewView(it, service) })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = fullScreen, modifier = Modifier.weight(1f)) { Text("全屏显示") }
                    if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
                        FilledTonalButton(onClick = { openFloatingWindow(state) }, modifier = Modifier.weight(1f)) { Text("悬浮窗") }
                    }
                }
            }
        }
    }

    @Composable
    private fun InstrumentStatus(
        state: ProjectionState, onHome: Boolean = false,
    ) {
        val model = state.model
        val prompt = when {
            state.connecting -> state.connection
            !state.connected && state.pictureReady -> "手机已有画面，仪表尚未连接 · " + model.connectionMethod
            !state.connected -> "仪表尚未连接 · " + model.connectionMethod
            !state.outputRunning -> state.connection
            else -> state.output
        }
        if (onHome) {
            Text(prompt, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
        }
        if (onHome && !state.connected && !state.connecting && !state.carLifeRunning) {
            Text(model.setup, style = MaterialTheme.typography.bodySmall)
        } else if (!state.outputRunning && state.carLifeRunning && !state.connecting) {
            val detail = if (!state.connected && state.connection != "仪表未连接") state.connection else state.output
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }

    @Composable
    private fun OutputSelectionMark(selected: Boolean) {
        if (selected) Icon(Icons.Outlined.Check, "当前选中")
        else Spacer(Modifier.size(24.dp))
    }

    @Composable
    private fun HotspotChoice(service: ProjectionService, state: ProjectionState) {
        val model = state.model
        val ap = state.hotspot
        var confirming by remember(model, ap) { mutableStateOf(false) }
        Text("仪表热点（AP）", Modifier.padding(start = 16.dp, top = 12.dp), fontWeight = FontWeight.SemiBold)
        Text(ap?.label ?: "未发现可用热点。如车机提供热点，请在系统加入仪表 Wi-Fi 后返回检查。",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        if (ap != null) {
            if (model.usesNamedAp && ap.ssid == null &&
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                Setting(Icons.Outlined.Settings, Blue, "允许读取热点名称", subtitle = "需要精确位置权限和系统定位开关") {
                    instrumentHotspotPermission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                }
            } else {
                Setting(Icons.Outlined.Share, Indigo, "使用当前仪表热点") {
                    confirming = true
                }
            }
            if (confirming) AlertDialog(
                onDismissRequest = { confirming = false },
                title = { Text("确认这是仪表热点？") },
                text = { Text(ap.label + "\n请在系统中核对名称和网关。连接后可能立即投屏，切勿选择家庭或办公网络。") },
                confirmButton = { TextButton(onClick = {
                    confirming = false
                    service.connectInstrumentAp(ap)
                }) { Text("确认连接") } },
                dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } })
        }
    }

    @Composable
    private fun Output(service: ProjectionService, state: ProjectionState) {
        var editingArea by remember(state.model) { mutableStateOf(false) }
        LaunchedEffect(state.model, resumed, state.connected, state.connecting) {
            if (resumed && !state.connected && !state.connecting) service.inspectConnections()
        }
        Group("输出设置") {
            Setting(Icons.Outlined.Share, Indigo, "当前输出", state.model.title, enabled = false)
            Rule()
            Setting(Icons.Outlined.Build, Gray, "显示区域", enabled = !state.outputRunning) { editingArea = true }
            Rule()
            Setting(if (state.connected) Icons.Outlined.CheckCircle else Icons.Outlined.Share,
                if (state.connected) Green else Gray, state.connection)
            Rule()
            if (!state.connected) {
                Text(state.model.connectionMethod + "\n" + state.model.setup,
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            if (!state.connected && !state.connecting && state.model.supportsPeer) {
                Rule()
                Setting(Icons.Outlined.Refresh, Blue, "检查已有连接",
                    subtitle = "同时检查已有的 P2P 组和仪表热点") {
                    requestWifiAccess(checkOnly = true)
                }
                state.existingPeer?.let { peer ->
                    if (state.model.matchesP2p(peer.name(), state.showAllP2pDevices)) {
                        Setting(Icons.Outlined.CheckCircle, Green, "使用已连接的 P2P 设备",
                            subtitle = peer.name() + " · " + peer.mac()) { service.reusePeer(peer) }
                    } else {
                        Text("检测到已有 P2P 连接，名称未匹配此档位。请核对设备，必要时显示全部设备。",
                            Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
                Rule()
                Setting(Icons.Outlined.Search, Blue, "扫描 P2P 仪表", onClick = ::scan)
                Rule()
                Setting(Icons.Outlined.Settings, Gray, "显示全部 P2P 设备", trailing = {
                    Switch(state.showAllP2pDevices, onCheckedChange = service::setShowAllP2pDevices)
                })
                if (state.showAllP2pDevices) {
                    Text("请核对设备名称和 MAC 地址，再选择与当前输出对应的仪表。",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.peers.isNotEmpty() && state.peers.none { state.model.matchesP2p(it.deviceName, state.showAllP2pDevices) }) {
                    Text("没有匹配的设备。可开启「显示全部 P2P 设备」核对名称和地址。",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                }
                if (wifiPermissionDenied) {
                    Text("请在应用权限中允许附近 Wi-Fi 设备或精确位置，然后重新扫描。",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = {
                        open("package:$packageName", android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("打开应用权限设置") }
                }
                state.peers.filter { state.model.matchesP2p(it.deviceName, state.showAllP2pDevices) }
                    .sortedBy { it.deviceName.orEmpty() }.forEach { device ->
                        Rule()
                        Setting(ImageVector.vectorResource(R.drawable.ic_output_screen), Indigo, device.deviceName.orEmpty(), device.deviceAddress.orEmpty()) {
                            service.connect(device)
                        }
                    }
                if (state.model.supportsAp) {
                    Rule()
                    HotspotChoice(service, state)
                }
            }
            if (state.connected || state.connecting) {
                Rule()
                Setting(Icons.Outlined.Close, Red, "断开仪表", onClick = service::disconnect)
            }
        }
        Group("连接测试与投屏") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InstrumentStatus(state)
                state.outputFailure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Text(when {
                    state.testPattern -> "观察仪表上的图案是否持续变化。测试结束后点「停止测试」，再启动 CarLife。"
                    state.outputRunning -> state.output
                    state.testFinished -> "测试已停止。若刚才能看到动态图案，现在可回首页启动本机 CarLife。若无画面，请核对连接。"
                    !state.connected -> "先按上方步骤连接仪表。连接后可单独发送动态测试图，无需启动 CarLife。"
                    state.carLifeRunning -> "点「投送 CarLife」恢复仪表画面。要单独测试，请先停止 CarLife。"
                    else -> "先发送动态测试图，确认仪表图案持续变化，再停止测试并回首页启动 CarLife。"
                }, style = MaterialTheme.typography.bodyMedium)
            }
            Rule()
            if (state.testPattern) {
                Setting(ImageVector.vectorResource(R.drawable.ic_stop_screen), Red, "停止测试") { service.stopTest() }
            } else if (state.outputRunning) {
                Setting(ImageVector.vectorResource(R.drawable.ic_stop_screen), Red, "停止仪表投屏") { service.pauseOutput() }
            } else if (state.carLifeRunning) {
                Setting(Icons.Outlined.PlayArrow, Blue, "投送 CarLife", enabled = state.connected) {
                    service.resumeOutput(hasWifiPermission())
                }
            } else {
                Setting(ImageVector.vectorResource(R.drawable.ic_test_grid), Orange, "动态测试图", enabled = state.connected) { service.startOutput(true) }
            }
        }
        if (editingArea) {
            OutputDisplayAreaDialog(state.model, service.displayArea(state.model), dismiss = { editingArea = false }) {
                service.saveDisplayArea(state.model, it)
                editingArea = false
            }
        }
    }

    @Composable
    private fun VehicleName(service: ProjectionService, state: ProjectionState) {
        var editingVehicle by remember { mutableStateOf(false) }
        var vehicleName by remember { mutableStateOf("") }
        Group("车辆名称") {
            Setting(Icons.Outlined.Build, Blue, "编辑显示名称", state.vehicleLabel.ifBlank { "使用默认名称" }) {
                vehicleName = state.vehicleLabel
                editingVehicle = true
            }
        }
        if (editingVehicle) {
            AlertDialog(onDismissRequest = { editingVehicle = false }, title = { Text("车辆名称") },
                text = {
                    androidx.compose.material3.OutlinedTextField(vehicleName, { vehicleName = it.take(40) },
                        singleLine = true, label = { Text("CarWithin 内的显示名称") })
                },
                confirmButton = {
                    TextButton(onClick = { service.setVehicleLabel(vehicleName); editingVehicle = false }) { Text("保存") }
                },
                dismissButton = { TextButton(onClick = { editingVehicle = false }) { Text("取消") } })
        }
    }

    private fun open(url: String, action: String = Intent.ACTION_VIEW) {
        runCatching { startActivity(Intent(action).apply { if (url.isNotEmpty()) data = android.net.Uri.parse(url) }) }
            .onFailure { android.widget.Toast.makeText(this, "找不到可打开此链接的应用", android.widget.Toast.LENGTH_SHORT).show() }
    }

    private fun hasWifiPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
        else Manifest.permission.ACCESS_FINE_LOCATION
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun scan() = requestWifiAccess(checkOnly = false)

    private fun requestWifiAccess(checkOnly: Boolean) {
        inspectOnly = checkOnly
        if (hasWifiPermission()) {
            wifiPermissionDenied = false
            if (checkOnly) projection?.inspectConnections() else projection?.scan()
        } else permissions.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        )
    }

    private fun previewView(context: Context, service: ProjectionService) = PreviewView(context, service, { fullAmapEnabled }) {
        if (!service.state.value.fullAmapPending) {
            val state = service.state.value
            lifecycleScope.launch { openFullAmap(service, state.width, state.height, resumeExisting = true) }
        }
    }

    // HyperOS may block a cold launch onto the CarWith display. Keep the current
    // navigation task intact and return to the existing CarWithin activity.
    private fun warmUpAmapForXiaomi() {
        val amap = packageManager.getLaunchIntentForPackage("com.autonavi.minimap")
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            ?: return
        val self = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        runCatching { startActivities(arrayOf(amap, self)) }
    }

    private suspend fun openFullAmap(service: ProjectionService, width: Int, height: Int, resumeExisting: Boolean = false) {
        if (Build.VERSION.SDK_INT < 29 || !fullAmapEnabled) return
        val amap = if (resumeExisting || selectedHost == LocalCarLifeHost.XIAOMI) {
            // The regular launcher brings the map task forward without ending current guidance.
            packageManager.getLaunchIntentForPackage("com.autonavi.minimap")
                ?.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED) ?: return
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse("androidamap://rootmap?sourceApplication=CarWithin"))
                .setPackage("com.autonavi.minimap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (amap.resolveActivity(packageManager) == null) return
        val displays = getSystemService(DisplayManager::class.java)
        val tasks = getSystemService(ActivityManager::class.java)
        repeat(8) {
            if (!fullAmapEnabled || !service.state.value.pictureReady) return
            // OPPO Car+ names its display Mirage_car_display. Xiaomi CarWith uses com.miui.carlink for the
            // CarLife picture and com.xiaomi.ucar.minimap for a smaller card, which the size check excludes.
            val target = displays.displays.singleOrNull {
                it.name in CAR_DISPLAYS && it.mode.physicalWidth == width && it.mode.physicalHeight == height
            }
            if (target != null) {
                val id = target.displayId
                val opened = runCatching {
                    check(tasks.isActivityStartAllowedOnDisplay(this, id, amap))
                    startActivity(amap, ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle())
                }.isSuccess
                service.record(when {
                    !opened -> "系统暂未允许在车机显示屏打开高德手机版"
                    resumeExisting -> "已在车机画面打开高德手机版"
                    else -> "已打开高德手机版 · 搜索目的地后选骑行 → 电动车，或摩托车"
                })
                return
            }
            delay(250)
        }
        service.record("未识别到与 CarLife 画面匹配的车机显示屏")
    }

    /** HyperOS freezes apps a few seconds after screen off unless their battery policy is unrestricted. */
    private fun isUnrestricted() =
        getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun openAppDetails() {
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null)))
        }
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
    }
}

private val Blue = UiColor(0xFF317BE6)
private val Indigo = UiColor(0xFF584CE2)
private val CAR_DISPLAYS = setOf("Mirage_car_display", "com.miui.carlink")
private val Orange = UiColor(0xFFB9500D)
private val Red = UiColor(0xFFBA3650)
private val Purple = UiColor(0xFF9E33B7)
private val Green = UiColor(0xFF357E46)
private val Gray = UiColor(0xFF686870)

@Composable
private fun FullscreenDrawerAction(label: String, danger: Boolean = false, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(0.dp),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Start,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun NavigationButton(
    icon: ImageVector, label: String, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick, modifier.size(48.dp), colors = IconButtonDefaults.iconButtonColors(
        containerColor = if (primary) colors.primary else colors.surface,
        contentColor = if (primary) colors.onPrimary else colors.onSurface,
    )) { Icon(icon, label) }
}

@Composable
internal fun Group(
    title: String? = null,
    titleStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        if (title != null) Text(title, Modifier.padding(horizontal = 18.dp),
            style = titleStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Surface(shape = RoundedCornerShape(25.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
internal fun Rule() = HorizontalDivider(Modifier.padding(start = 65.dp, end = 18.dp),
    color = MaterialTheme.colorScheme.outlineVariant)

@Composable
internal fun Setting(
    icon: ImageVector, accent: UiColor, label: String, detail: String? = null,
    enabled: Boolean = true, external: Boolean = false, trailing: (@Composable () -> Unit)? = null,
    selector: Boolean = false, chevron: Boolean = true, subtitle: String? = null, onClick: (() -> Unit)? = null,
) {
    val action = if (onClick == null) Modifier else Modifier.clickable(enabled = enabled, onClick = onClick)
    val colors = MaterialTheme.colorScheme
    val detailBelow = LocalDensity.current.fontScale >= 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth().then(action).heightIn(min = 56.dp)
        .padding(horizontal = 18.dp, vertical = 10.dp)) {
        val inlineDetail = !detailBelow && maxWidth >= 255.dp
        val detailWidth = maxWidth * 0.42f
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(29.dp).background(if (enabled) accent else colors.surfaceVariant, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = if (enabled) UiColor.White else colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                if (detail != null && !inlineDetail) Text(detail, style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant)
            }
            if (detail != null && inlineDetail) Text(detail, Modifier.widthIn(max = detailWidth),
                textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            if (trailing != null) trailing()
            else if (onClick != null && enabled && chevron) Icon(
                when {
                    external -> ImageVector.vectorResource(R.drawable.ic_external_link)
                    selector -> Icons.Outlined.KeyboardArrowDown
                    else -> Icons.AutoMirrored.Outlined.KeyboardArrowRight
                },
                contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(17.dp),
            )
        }
    }
}

private class PreviewView(
    context: Context,
    private val service: ProjectionService,
    private val fullAmapEnabled: () -> Boolean,
    private val openAmap: () -> Unit,
) :
    SurfaceView(context), SurfaceHolder.Callback {
    private var surface: android.view.Surface? = null
    private var dragging = false
    private var lastX = 0f
    private var lastY = 0f
    private var dockDown: Pair<Float, Float>? = null
    private var gesture = 0
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val ui = Handler(Looper.getMainLooper())

    init {
        holder.addCallback(this)
        contentDescription = "CarLife 画面与触控区域"
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surface = holder.surface
        service.attachPreview(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        gesture++
        cancelTouch()
        surface?.let(service::detachPreview)
        surface = null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture++
                if (fullAmapEnabled() && width > 0 && height > 0 && service.state.value.pictureReady &&
                    AmapDock.isInSlot(event.x / width, event.y / height)) {
                    dockDown = event.x to event.y
                    parent.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                dragging = send(event, MotionEvent.ACTION_DOWN)
                if (dragging) parent.requestDisallowInterceptTouchEvent(true)
                return dragging
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN -> {
                val down = dockDown
                if (down != null) {
                    if (event.actionMasked == MotionEvent.ACTION_MOVE &&
                        abs(event.x - down.first) <= touchSlop && abs(event.y - down.second) <= touchSlop) return true
                    dockDown = null
                    dragging = service.touch(MotionEvent.ACTION_DOWN, down.first / width, down.second / height)
                }
                if (dragging && event.actionMasked == MotionEvent.ACTION_MOVE) send(event, MotionEvent.ACTION_MOVE)
            }
            MotionEvent.ACTION_UP -> {
                val down = dockDown
                if (down != null) {
                    dockDown = null
                    parent.requestDisallowInterceptTouchEvent(false)
                    handleDockTap(down, event.x, event.y)
                    performClick()
                    return true
                }
                if (!dragging) return false
                send(event, MotionEvent.ACTION_UP)
                dragging = false
                parent.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                cancelTouch()
                return true
            }
        }
        return dragging
    }

    override fun performClick(): Boolean = super.performClick()

    private fun handleDockTap(down: Pair<Float, Float>, x: Float, y: Float) {
        val startX = down.first / width
        val startY = down.second / height
        val endX = x / width
        val endY = y / height
        fun forward() {
            service.touch(MotionEvent.ACTION_DOWN, startX, startY)
            service.touch(MotionEvent.ACTION_UP, endX, endY)
        }
        if (!AmapDock.isInSlot(endX, endY) || abs(x - down.first) > touchSlop || abs(y - down.second) > touchSlop) {
            forward()
            return
        }

        val serial = gesture
        // Scale the whole video frame first. The decoder buffer size can differ from the view size.
        val pixels = Bitmap.createBitmap(320, 150, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(this, pixels, { result ->
                val isAmap = result == PixelCopy.SUCCESS && AmapDock.matches(
                    pixels.getPixel(7, 40), pixels.getPixel(10, 44), pixels.getPixel(12, 46))
                pixels.recycle()
                if (gesture == serial && isAttachedToWindow && service.state.value.pictureReady) {
                    if (isAmap && fullAmapEnabled()) openAmap() else forward()
                }
            }, ui)
        } catch (_: IllegalArgumentException) {
            pixels.recycle()
            forward()
        }
    }

    private fun send(event: MotionEvent, action: Int): Boolean {
        if (width <= 0 || height <= 0) return false
        lastX = (event.x / width).coerceIn(0f, 1f)
        lastY = (event.y / height).coerceIn(0f, 1f)
        return service.touch(action, lastX, lastY)
    }

    private fun cancelTouch() {
        if (dockDown != null) {
            dockDown = null
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        if (dragging) {
            service.touch(MotionEvent.ACTION_UP, lastX, lastY)
            parent?.requestDisallowInterceptTouchEvent(false)
            dragging = false
        }
    }
}
