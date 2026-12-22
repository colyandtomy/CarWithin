package com.example.carwithin

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.carwithin.core.data.identity.InstrumentIdentityRepository
import com.example.carwithin.core.data.log.AndroidLogWriter
import com.example.carwithin.core.data.settings.HostPreferenceStore
import com.example.carwithin.core.data.settings.NavigationSettingsRepository
import com.example.carwithin.core.data.settings.ProjectionSettingsRepository
import com.example.carwithin.core.data.settings.SettingsKeys
import com.example.carwithin.core.data.store.SharedPreferencesKeyValueStore
import com.example.carwithin.core.media.CarLifeMediaSession
import com.example.carwithin.core.media.video.H264EncoderFactory
import com.example.carwithin.core.media.video.TestPatternFrameSource
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.platform.hotspot.AndroidHotspotConnector
import com.example.carwithin.core.platform.hotspot.AndroidHotspotDetector
import com.example.carwithin.core.platform.p2p.AndroidP2pTransport
import com.example.carwithin.core.platform.system.AndroidClock
import com.example.carwithin.core.platform.system.AndroidDeviceInfo
import com.example.carwithin.core.platform.system.AndroidPermissionStatus
import com.example.carwithin.core.platform.system.AndroidScheduler
import com.example.carwithin.core.platform.system.AndroidScreenMetrics
import com.example.carwithin.core.platform.system.PowerPolicy
import com.example.carwithin.core.protocol.easyconn.DeviceDescriptor
import com.example.carwithin.core.protocol.easyconn.EasyConnTransportFactory
import com.example.carwithin.core.protocol.port.CarLifeProtocolFactory
import com.example.carwithin.core.protocol.port.CarLifeLinkFactory
import com.example.carwithin.core.protocol.port.OutputTransportFactory
import com.example.carwithin.core.session.engine.EngineDeps
import com.example.carwithin.core.session.engine.ProjectionEngine
import com.example.carwithin.core.session.output.OutputSessionController
import com.example.carwithin.core.session.port.CarLifeMediaFactory
import com.example.carwithin.core.session.port.ForegroundSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.Executor

/**
 * Manual composition root shared by the Activity and the foreground service. Keeping repositories
 * and platform adapters here preserves constructor injection without a DI framework.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val logWriter: AndroidLogWriter = AndroidLogWriter(appContext.filesDir)
    val settings = ProjectionSettingsRepository(
        SharedPreferencesKeyValueStore(appContext, SettingsKeys.FILE_PROJECTION)
    )
    val navigationSettings = NavigationSettingsRepository(
        SharedPreferencesKeyValueStore(appContext, SettingsKeys.FILE_NAVIGATION)
    )
    val hostPreferences = HostPreferenceStore(
        SharedPreferencesKeyValueStore(appContext, SettingsKeys.FILE_HOST_PREFERENCES)
    )
    val identityRepository = InstrumentIdentityRepository(
        SharedPreferencesKeyValueStore(appContext, SettingsKeys.FILE_IDENTITY)
    )
    val clock = AndroidClock()
    val permissions = AndroidPermissionStatus(appContext)
    val powerPolicy = PowerPolicy(appContext)
    val deviceInfo = AndroidDeviceInfo(appContext)
    val screenMetrics = AndroidScreenMetrics(appContext)
    val protocolFactory: CarLifeProtocolFactory = CarLifeLinkFactory()
    val outputTransportFactory: OutputTransportFactory = EasyConnTransportFactory(
        identityRepository,
        DeviceDescriptor(
            brand = Build.BRAND,
            model = Build.MODEL,
            osVersion = "Android ${Build.VERSION.RELEASE}",
            packageName = appContext.packageName,
            versionCode = BuildConfig.VERSION_CODE,
        ),
    )

    fun createEngine(
        scope: CoroutineScope,
        foreground: ForegroundSession,
        protocolExecutor: Executor,
        outputExecutor: Executor,
    ): ProjectionEngine {
        val deps = EngineDeps(
            settings = settings,
            navigationSettings = navigationSettings,
            hostPreferences = hostPreferences,
            peerTransport = AndroidP2pTransport(appContext, clock),
            hotspotDetector = AndroidHotspotDetector(appContext),
            hotspotConnector = AndroidHotspotConnector(appContext),
            protocolFactory = protocolFactory,
            mediaFactory = CarLifeMediaFactory { host, profile, listener ->
                CarLifeMediaSession(
                    callbackHandler = Handler(Looper.getMainLooper()),
                    host = host,
                    audioManager = appContext.getSystemService(AudioManager::class.java),
                    physicalOutput = null,
                    profile = profile,
                    listener = listener,
                )
            },
            outputSessionFactory = OutputSessionController(
                transportFactory = outputTransportFactory,
                encoderFactory = H264EncoderFactory(),
                clock = clock,
                executor = outputExecutor,
            ),
            testPatternSourceFactory = { TestPatternFrameSource() },
            screenMetrics = screenMetrics,
            permissions = permissions,
            foreground = foreground,
            clock = clock,
            scheduler = AndroidScheduler(),
            logWriter = logWriter,
            deviceInfo = deviceInfo,
            protocolExecutor = protocolExecutor,
            engineDispatcher = Dispatchers.Main.immediate,
            spec = InstrumentCatalog.default,
            previewLog = { Log.i("CarWithinPreview", it) },
        )
        return ProjectionEngine(deps, scope)
    }
}
