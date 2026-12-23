package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.engine.ProjectionState
import com.example.carwithin.core.session.engine.LogEntry
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.core.designsystem.component.LogTone
import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.error.ProjectionError
import com.example.carwithin.core.session.link.LinkKind
import com.example.carwithin.feature.projection.HomeConnectionState
import com.example.carwithin.core.session.link.LinkState
import com.example.carwithin.core.session.output.OutputSource
import com.example.carwithin.core.session.output.OutputState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address

class ProjectionUiMapperTest {
    private val oppo: HostSpec = CarLifeHostCatalog.OPPO
    private val xiaomi: HostSpec = CarLifeHostCatalog.XIAOMI

    @Test fun resolvesInstalledHostAndAutomaticLabel() {
        val env = ProjectionEnvironment(installedHosts = listOf(xiaomi))
        val ui = ProjectionUiMapper.map(
            bound = true,
            session = ProjectionState(),
            environment = env,
            preferredHostName = null,
            resumed = true,
            floatingPreview = false,
        )
        assertEquals(xiaomi, ui.selectedHost)
        assertEquals("自动 · 小米 CarWith", ui.hostLabel)
        assertTrue(ui.idle)
    }

    @Test fun preferredHostMustBeInstalledOtherwiseAutoSelectionWins() {
        val env = ProjectionEnvironment(installedHosts = listOf(oppo))
        val ui = ProjectionUiMapper.map(
            bound = true,
            session = ProjectionState(),
            environment = env,
            preferredHostName = xiaomi.id.name,
            resumed = false,
            floatingPreview = false,
        )
        assertNull(ui.preferredHost?.takeIf { it in env.installedHosts })
        assertEquals(oppo, ui.selectedHost)
        assertEquals("自动 · OPPO Car+", ui.hostLabel)
    }

    @Test fun homeStatusCoversHonorAndFallbackWording() {
        val state = ProjectionState()
        val selected = ProjectionUiMapper.map(
            bound = true,
            session = state,
            environment = ProjectionEnvironment(installedHosts = listOf(oppo)),
            preferredHostName = oppo.id.name,
            resumed = true,
            floatingPreview = false,
        )
        assertEquals("OPPO Car+", selected.homeStatus)

        val honorInstalled = ProjectionEnvironment(installedHosts = listOf(CarLifeHostCatalog.HONOR))
        assertEquals(
            "请在设置中选择荣耀车联（实验）",
            StatusTextMapper.homeStatus(state, null, honorInstalled),
        )
        assertEquals(
            "荣耀内置转换盒不支持同机连接",
            StatusTextMapper.homeStatus(
                state,
                null,
                ProjectionEnvironment(honorAdapterNeedsHost = true),
            ),
        )
        assertEquals("需要兼容车联组件", StatusTextMapper.homeStatus(state, null, ProjectionEnvironment()))
    }

    @Test fun instrumentPromptAndOutputGuideMatchLegacyBranches() {
        val disconnected = ProjectionState()
        assertEquals(
            "仪表尚未连接 · P2P 或仪表热点",
            StatusTextMapper.instrumentPrompt(disconnected),
        )

        val streaming = ProjectionState(input = CarLifeState.Streaming(1600 to 700, 30))
        val connected = streaming.copy(
            link = LinkState.Connected(route(), LinkKind.P2P, "P2P 已连接 · 仪表"),
        )
        assertEquals("P2P 已连接 · 仪表", StatusTextMapper.instrumentPrompt(connected))

        val testPattern = ProjectionState(
            output = OutputState.Streaming(
                OutputSource.TEST_PATTERN,
                1600 to 700,
                MediaSize(1600, 900),
            ),
            outputText = "发送中 · 来源 20.0 FPS",
        )
        assertTrue(StatusTextMapper.outputGuide(testPattern).startsWith("观察仪表上的图案"))
        assertEquals(
            "先按上方步骤连接仪表。连接后可单独发送动态测试图，无需启动 CarLife。",
            StatusTextMapper.outputGuide(ProjectionState()),
        )
        val finished = ProjectionState(testFinished = true)
        assertTrue(StatusTextMapper.outputGuide(finished).startsWith("测试已停止"))
    }

    @Test fun resolutionLabelsAndVehicleName() {
        val model = InstrumentCatalog.default
        assertEquals(
            "车机等比高清（1920×840）",
            StatusTextMapper.resolutionValue(CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL, 1920 to 840),
        )
        assertEquals("1920×1080", StatusTextMapper.resolutionValue(CarLifeResolutionMode.HD_1080, 1920 to 1080))
        assertTrue(
            StatusTextMapper.resolutionMenuLabel(CarLifeResolutionMode.HD_900, null)
                .startsWith("1600×900（")
        )
        val ui = ProjectionUiMapper.map(
            bound = true,
            session = ProjectionState(
                settings = ProjectionState().settings.copy(vehicleLabel = ""),
            ),
            environment = ProjectionEnvironment(),
            preferredHostName = null,
            resumed = true,
            floatingPreview = false,
        )
        assertEquals("我的爱车", ui.vehicleDisplayName)
        assertFalse(ui.fullAmapEnabled)
        assertEquals(CarLifeResolutionMode.entries.size, ui.resolutionOptions.size)
    }


    @Test fun homeConnectionStateTracksHotspotAndSavedConnection() {        assertEquals(HomeConnectionState.UNCONFIGURED, StatusTextMapper.homeConnectionState(ProjectionState()))
        val saved = ProjectionState(
            settings = ProjectionState().settings.copy(rememberedHotspot = "EASYCONN_5G-8F2A/aa:bb:cc:dd:ee:ff/192.168.49.1"),
        )
        assertEquals("EASYCONN_5G-8F2A", saved.savedConnectionName)
        assertEquals(HomeConnectionState.IDLE, StatusTextMapper.homeConnectionState(saved))
        assertEquals("仪表热点", StatusTextMapper.savedConnectionKind(saved))
        val connecting = saved.copy(hotspotState = HotspotState.Connecting("EASYCONN_5G-8F2A"))
        assertEquals(HomeConnectionState.CONNECTING, StatusTextMapper.homeConnectionState(connecting))
        val failed = saved.copy(hotspotState = HotspotState.Failed("连接失败"))
        assertEquals(HomeConnectionState.FAILED, StatusTextMapper.homeConnectionState(failed))
    }

    @Test fun greetingDateAndHotspotSorting() {
        assertEquals("上午好", StatusTextMapper.greeting(8))
        assertEquals("中午好", StatusTextMapper.greeting(12))
        assertEquals("下午好", StatusTextMapper.greeting(15))
        assertEquals("晚上好", StatusTextMapper.greeting(22))
        val model = InstrumentCatalog.default
        val state = ProjectionState(
            hotspotState = HotspotState.Scanned(
                listOf(
                    WifiHotspot("CoffeeShop", "00:00:00:00:00:01", -40, true),
                    WifiHotspot("EASYCONN_5G-8F2A", "00:00:00:00:00:02", -70, true),
                )
            )
        )
        val items = StatusTextMapper.hotspotItems(state, model)
        assertEquals(1, items.size)
        assertTrue(items[0].isInstrument)
        assertEquals("EASYCONN_5G-8F2A", items[0].network.ssid)
        assertEquals("-70 dBm（一般）", items[0].signalText)
    }

    @Test fun logLinesSplitTimestampAndClassifyTone() {
        val lines = StatusTextMapper.logLines(
            listOf(
                LogEntry(1L, "12:00:00.000 连接失败，请检查热点"),
                LogEntry(2L, "12:00:01.000 已连接仪表热点 · EASYCONN"),
                LogEntry(3L, "12:00:02.000 正在扫描附近热点"),
            )
        )
        assertEquals(3, lines.size)
        assertEquals("12:00:00.000", lines[0].timestamp)
        assertEquals(LogTone.ERROR, lines[0].tone)
        assertEquals(LogTone.SUCCESS, lines[1].tone)
        assertEquals(LogTone.NORMAL, lines[2].tone)
    }

    @Test fun quickActionAlwaysOffersStartOrStopRegardlessOfErrors() {
        assertFalse(StatusTextMapper.quickActionStop(ProjectionState()))
        assertTrue(
            StatusTextMapper.quickActionStop(
                ProjectionState(input = CarLifeState.Starting(null, 1080 to 2400))
            )
        )
        assertTrue(
            StatusTextMapper.quickActionStop(
                ProjectionState(input = CarLifeState.Streaming(1600 to 700, 30))
            )
        )
        assertTrue(
            StatusTextMapper.quickActionStop(
                ProjectionState(link = LinkState.Connecting("正在连接仪表", null, true))
            )
        )
        assertTrue(
            StatusTextMapper.quickActionStop(
                ProjectionState(hotspotState = HotspotState.Connecting("EASYCONN_5G-827265"))
            )
        )
        assertTrue(
            StatusTextMapper.quickActionStop(
                ProjectionState(output = OutputState.Starting(OutputSource.CARLIFE, route()))
            )
        )
        // 处于失败提示时，只要仍在运行就提供停止，否则提供启动，不会被“重试连接”替换。
        val failedAndRunning = ProjectionState(
            input = CarLifeState.Streaming(1600 to 700, 30),
            lastError = ProjectionError.Input("请检查组件与权限"),
            outputFailure = "请检查组件与权限",
        )
        assertTrue(StatusTextMapper.quickActionStop(failedAndRunning))
        val failedIdle = ProjectionState(
            input = CarLifeState.Failed(ProjectionError.Input("请检查组件与权限")),
            lastError = ProjectionError.Input("请检查组件与权限"),
            hotspotState = HotspotState.Failed("请检查组件与权限"),
        )
        assertFalse(StatusTextMapper.quickActionStop(failedIdle))
    }

    @Test fun peerScanningIsExposedToUiState() {
        val scanning = ProjectionState(link = LinkState.Disconnected(scanning = true))
        val ui = ProjectionUiMapper.map(
            bound = true,
            session = scanning,
            environment = ProjectionEnvironment(),
            preferredHostName = null,
            resumed = true,
            floatingPreview = false,
        )
        assertTrue(ui.peerScanning)
        val idleUi = ProjectionUiMapper.map(
            bound = true,
            session = ProjectionState(),
            environment = ProjectionEnvironment(),
            preferredHostName = null,
            resumed = true,
            floatingPreview = false,
        )
        assertFalse(idleUi.peerScanning)
    }

    private fun route(): InstrumentRoute = InstrumentRoute(
        PeerTarget("EASYCONN_5G-ABC", "AA:BB:CC:DD:EE:FF"),
        "p2p-wlan0-0",
        Inet4Address.getByName("192.168.49.1") as Inet4Address,
        Inet4Address.getByName("192.168.49.2") as Inet4Address,
        null,
    )
}
