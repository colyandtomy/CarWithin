package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.connection.PeerTarget
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentCatalog
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.model.profile.MediaSize
import com.example.carwithin.core.protocol.route.InstrumentRoute
import com.example.carwithin.core.session.engine.ProjectionState
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.link.LinkKind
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
        assertEquals(model.title, ui.vehicleDisplayName)
        assertFalse(ui.fullAmapEnabled)
        assertEquals(CarLifeResolutionMode.entries.size, ui.resolutionOptions.size)
    }

    private fun route(): InstrumentRoute = InstrumentRoute(
        PeerTarget("EASYCONN_5G-ABC", "AA:BB:CC:DD:EE:FF"),
        "p2p-wlan0-0",
        Inet4Address.getByName("192.168.49.1") as Inet4Address,
        Inet4Address.getByName("192.168.49.2") as Inet4Address,
        null,
    )
}
