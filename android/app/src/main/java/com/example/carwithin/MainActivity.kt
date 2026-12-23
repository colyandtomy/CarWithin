package com.example.carwithin

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.theme.CarWithinTheme
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.platform.host.AndroidHostDetector
import com.example.carwithin.core.platform.host.AndroidHostLauncher
import com.example.carwithin.core.platform.navigation.AmapNavigator
import com.example.carwithin.core.platform.system.ShortcutManagerGateway
import com.example.carwithin.core.platform.system.SystemIntents
import com.example.carwithin.feature.projection.ProjectionEnvironment
import com.example.carwithin.feature.projection.ProjectionUiEffect
import com.example.carwithin.feature.projection.ProjectionViewModel
import com.example.carwithin.feature.projection.ProjectionWindowEffects
import com.example.carwithin.feature.projection.ProjectionApp
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as CarWithinApp).container }
    private lateinit var viewModel: ProjectionViewModel
    private val hostDetector by lazy { AndroidHostDetector(this) }
    private val hostLauncher by lazy {
        AndroidHostLauncher(this) { message -> viewModel.recordLog(message) }
    }
    private val systemIntents by lazy { SystemIntents(this) }
    private val amapNavigator by lazy {
        AmapNavigator(
            activity = this,
            fullAmapEnabled = { viewModel.uiState.value.fullAmapEnabled },
            isXiaomiHost = { viewModel.uiState.value.selectedHost?.id == CarLifeHostId.XIAOMI },
            pictureReady = { viewModel.uiState.value.pictureReady },
            log = { message -> viewModel.recordLog(message) },
        )
    }

    private var bound = false
    private var resumed = false
    private var pendingWifiCheckOnly = false
    private var immersiveFullscreen = false
    private var cutoutModeBeforeImmersive: Int? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            viewModel.bind((binder as ProjectionService.LocalBinder).client)
            runCarLifeShortcut()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            viewModel.unbind()
        }
    }

    private val wifiPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = container.permissions.hasWifiPermission()
            viewModel.onWifiPermissionResult(granted, pendingWifiCheckOnly)
            refreshEnvironment()
        }
    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = container.permissions.hasFineLocation()
            viewModel.onLocationPermissionResult(granted)
            refreshEnvironment()
        }
    private val hotspotPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val granted = container.permissions.hasWifiPermission() &&
                container.permissions.hasFineLocation()
            viewModel.onHotspotPermissionResult(granted)
            refreshEnvironment()
        }
    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshEnvironment()
        }

    private val windowEffects = object : ProjectionWindowEffects {
        override fun updateImmersiveFullscreen(enabled: Boolean) {
            if (immersiveFullscreen == enabled) return
            immersiveFullscreen = enabled
            applyImmersiveWindow(enabled)
        }

        override fun updateOrientation(landscape: Boolean) {
            requestedOrientation = if (landscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }

        override fun updatePreviewImeProtection(enabled: Boolean) {
            // Keep Back/gesture input deliverable while the preview's input method belongs to the virtual display.
            if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        viewModel = ViewModelProvider(
            this,
            ProjectionViewModel.Factory(buildEnvironment()),
        )[ProjectionViewModel::class.java]
        lifecycleScope.launch {
            viewModel.effects.collect { effect -> handleEffect(effect) }
        }
        bound = bindService(Intent(this, ProjectionService::class.java), connection, Context.BIND_AUTO_CREATE)
        setContent { CarWithinTheme { ProjectionApp(viewModel, windowEffects) } }
        ShortcutManagerGateway.publish(this, CarLifeShortcutActivity::class.java) { command ->
            when (command) {
                ShortcutManagerGateway.Command.START -> DesignR.drawable.ic_output_screen
                ShortcutManagerGateway.Command.STOP -> DesignR.drawable.ic_stop_screen
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        refreshEnvironment()
        viewModel.setResumed(true)
        runCarLifeShortcut()
    }

    override fun onPause() {
        resumed = false
        viewModel.setResumed(false)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCarLifeShortcut()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        viewModel.setFloatingPreview(isInPictureInPictureMode)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Re-hide bars after a dialog, notification shade, or PiP return gives the window focus back.
        if (hasFocus && immersiveFullscreen) applyImmersiveWindow(true)
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
    }

    private fun buildEnvironment(): ProjectionEnvironment = ProjectionEnvironment(
        sdkInt = Build.VERSION.SDK_INT,
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        installedHosts = hostDetector.installed(),
        honorAdapterNeedsHost = hostDetector.honorAdapterNeedsSeparateHost(),
        wifiPermissionGranted = container.permissions.hasWifiPermission(),
        fineLocationGranted = container.permissions.hasFineLocation(),
        wifiEnabled = (getSystemService(WifiManager::class.java))?.isWifiEnabled == true,
        unrestricted = container.powerPolicy.isUnrestricted(),
        hasPictureInPicture = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE),
        fullscreenDrawerHintSeen = container.navigationSettings.fullscreenDrawerHintSeen(),
        cameraPermissionGranted =
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
    )

    private fun refreshEnvironment() {
        if (::viewModel.isInitialized) viewModel.updateEnvironment(buildEnvironment())
    }

    private fun runCarLifeShortcut() {
        if (!resumed || !viewModel.isBound) return
        when (ShortcutManagerGateway.consume(intent)) {
            ShortcutManagerGateway.Command.START -> viewModel.startCarLife()
            ShortcutManagerGateway.Command.STOP -> viewModel.stopCarLife()
            null -> Unit
        }
    }

    private fun handleEffect(effect: ProjectionUiEffect) {
        when (effect) {
            is ProjectionUiEffect.ShowToast -> Unit // Rendered by the in-app toast host.
            is ProjectionUiEffect.LaunchHost -> hostLauncher.launch(effect.host)
            is ProjectionUiEffect.OpenUrl -> systemIntents.openUrl(effect.url)
            is ProjectionUiEffect.OpenSettings -> systemIntents.openSettings(effect.action, effect.data)
            is ProjectionUiEffect.RequestWifiPermission -> requestWifiPermission(effect.checkOnly)
            ProjectionUiEffect.RequestLocationPermission -> locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            )
            ProjectionUiEffect.RequestHotspotPermission -> requestHotspotPermission()
            ProjectionUiEffect.RequestCameraPermission ->
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            is ProjectionUiEffect.OpenFullAmap -> lifecycleScope.launch {
                amapNavigator.openFullMap(effect.width, effect.height, effect.resumeExisting)
            }
            ProjectionUiEffect.WarmUpAmap -> amapNavigator.warmUpForXiaomi()
            is ProjectionUiEffect.EnterPictureInPicture ->
                enterFloatingWindow(effect.width, effect.height)
            ProjectionUiEffect.OpenAppDetails -> systemIntents.openAppDetails()
            ProjectionUiEffect.RefreshEnvironment -> refreshEnvironment()
        }
    }

    private fun requestHotspotPermission() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        hotspotPermissionLauncher.launch(permissions.toTypedArray())
    }

    private fun requestWifiPermission(checkOnly: Boolean) {
        pendingWifiCheckOnly = checkOnly
        wifiPermissionLauncher.launch(
            if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun enterFloatingWindow(width: Int, height: Int) {
        val ratio = (width.toFloat() / height.coerceAtLeast(1)).coerceIn(0.5f, 2.3f)
        enterPictureInPictureMode(
            PictureInPictureParams.Builder()
                .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
                .build()
        )
    }

    private fun applyImmersiveWindow(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (enabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (cutoutModeBeforeImmersive == null) {
                    cutoutModeBeforeImmersive = window.attributes.layoutInDisplayCutoutMode
                }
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
}
