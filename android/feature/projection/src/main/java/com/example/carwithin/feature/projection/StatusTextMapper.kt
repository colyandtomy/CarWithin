package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.connection.WifiHotspot
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.designsystem.component.LogLine
import com.example.carwithin.core.designsystem.component.LogTone
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.session.engine.ProjectionState
import com.example.carwithin.core.session.engine.LogEntry
import com.example.carwithin.core.session.input.CarLifeState
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.core.session.output.OutputState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** All derived Chinese display strings, kept pure so they can be unit-tested verbatim. */
object StatusTextMapper {
    private val HOME_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy年M月d日 EEEE HH:mm", Locale.SIMPLIFIED_CHINESE)

    fun greeting(hour: Int): String = when (hour) {
        in 5..10 -> "上午好"
        in 11..13 -> "中午好"
        in 14..17 -> "下午好"
        else -> "晚上好"
    }

    fun homeDate(now: LocalDateTime): String = now.format(HOME_DATE_FORMAT)

    fun signalDescription(rssi: Int): String {
        val quality = when {
            rssi >= -60 -> "良好"
            rssi >= -75 -> "一般"
            else -> "较弱"
        }
        return "$rssi dBm（$quality）"
    }

    fun homeConnectionState(state: ProjectionState): HomeConnectionState {
        val failed = state.lastError != null || state.outputFailure != null ||
            state.input is CarLifeState.Failed || state.output is OutputState.Failed ||
            state.hotspotState is HotspotState.Failed
        return when {
            state.hotspotState is HotspotState.Connecting -> HomeConnectionState.CONNECTING
            state.connecting -> HomeConnectionState.CONNECTING
            failed -> HomeConnectionState.FAILED
            state.carLifeRunning && state.connected -> HomeConnectionState.CONNECTED
            state.carLifeRunning || state.outputRunning -> HomeConnectionState.RUNNING_UNLINKED
            state.savedConnectionName == null && !state.connected -> HomeConnectionState.UNCONFIGURED
            else -> HomeConnectionState.IDLE
        }
    }

    /**
     * Whether the primary quick action should stop: any running output/CarLife session or
     * an in-flight instrument connection counts as active, even if a stale error is present.
     */
    fun quickActionStop(state: ProjectionState): Boolean =
        state.carLifeRunning || state.outputRunning || state.connecting ||
            state.hotspotState is HotspotState.Connecting

    fun connectionBadge(state: ProjectionState): String = when {
        state.connecting || state.hotspotState is HotspotState.Connecting -> "连接中"
        state.connected -> "已连接"
        else -> "未连接"
    }

    fun connectionBadgeActive(state: ProjectionState): Boolean =
        state.connecting || state.hotspotState is HotspotState.Connecting || state.connected

    fun savedConnectionKind(state: ProjectionState): String? = when {
        state.savedConnectionName == null -> null
        state.savedConnectionIsP2p -> "P2P 设备"
        else -> "仪表热点"
    }

    fun hotspotItems(state: ProjectionState, model: InstrumentSpec): List<HotspotScanItem> {
        val networks = (state.hotspotState as? HotspotState.Scanned)?.networks ?: return emptyList()
        return networks
            .filter { model.matches(it.ssid) }
            .sortedWith(
                compareByDescending<WifiHotspot> { model.matches(it.ssid) }
                    .thenByDescending { it.rssi }
            )
            .map { network ->
                HotspotScanItem(
                    network = network,
                    isInstrument = model.matches(network.ssid),
                    signalText = signalDescription(network.rssi),
                )
            }
    }

    fun homeStatus(
        state: ProjectionState,
        selectedHost: HostSpec?,
        environment: ProjectionEnvironment,
    ): String = when {
        state.carLifeRunning -> state.sourceText
        selectedHost != null -> selectedHost.title
        environment.installedHosts.any { it.id == CarLifeHostId.HONOR } ->
            "请在设置中选择荣耀车联（实验）"
        environment.honorAdapterNeedsHost -> "荣耀内置转换盒不支持同机连接"
        else -> "需要兼容车联组件"
    }

    fun instrumentPrompt(state: ProjectionState): String {
        val model = state.model
        return when {
            state.connecting -> state.connectionText
            !state.connected && state.pictureReady -> "手机已有画面，仪表尚未连接 · " + model.connectionMethod
            !state.connected -> "仪表尚未连接 · " + model.connectionMethod
            !state.outputRunning -> state.connectionText
            else -> state.outputText
        }
    }

    fun instrumentSetupHint(state: ProjectionState): String? {
        val model = state.model
        return if (!state.connected && !state.connecting && !state.carLifeRunning) model.setup else null
    }

    fun instrumentFlowDetail(state: ProjectionState): String? {
        if (state.outputRunning || !state.carLifeRunning || state.connecting) return null
        return if (!state.connected && state.connectionText != "仪表未连接") {
            state.connectionText
        } else {
            state.outputText
        }
    }

    fun outputGuide(state: ProjectionState): String = when {
        state.testPattern -> "观察仪表上的图案是否持续变化。测试结束后点「停止测试」，再启动 CarLife。"
        state.outputRunning -> state.outputText
        state.testFinished -> "测试已停止。若刚才能看到动态图案，现在可回首页启动本机 CarLife。若无画面，请核对连接。"
        !state.connected -> "先按上方步骤连接仪表。连接后可单独发送动态测试图，无需启动 CarLife。"
        state.carLifeRunning -> "点「投送 CarLife」恢复仪表画面。要单独测试，请先停止 CarLife。"
        else -> "先发送动态测试图，确认仪表图案持续变化，再停止测试并回首页启动 CarLife。"
    }

    fun resolutionValue(mode: CarLifeResolutionMode, resolved: CanvasSize): String = when (mode) {
        CarLifeResolutionMode.PHONE_PROPORTIONAL,
        CarLifeResolutionMode.INSTRUMENT_SMOOTH,
        CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL ->
            "${mode.title}（${resolved.first}×${resolved.second}）"
        else -> mode.title
    }

    fun resolutionMenuLabel(mode: CarLifeResolutionMode, size: CanvasSize?): String = when (mode) {
        CarLifeResolutionMode.PHONE_PROPORTIONAL,
        CarLifeResolutionMode.INSTRUMENT_SMOOTH,
        CarLifeResolutionMode.INSTRUMENT_PROPORTIONAL ->
            if (size != null) "${mode.title} · ${size.first}×${size.second}（${mode.note}）"
            else "${mode.title}（${mode.note}）"
        else -> "${mode.title}（${mode.note}）"
    }

    fun vehicleDisplayName(state: ProjectionState): String =
        state.vehicleLabel.ifBlank { ProjectionDefaults.DEFAULT_VEHICLE_NAME }

    /** Splits the engine's "HH:mm:ss.SSS message" log line for the console log panel. */
    fun splitLogLine(line: String): Pair<String, String> {
        val trimmed = line.trim()
        val index = trimmed.indexOf(' ')
        if (index <= 0) return "" to trimmed
        return trimmed.substring(0, index) to trimmed.substring(index + 1)
    }

    fun logTone(message: String): LogTone = when {
        ERROR_KEYWORDS.any { it in message } -> LogTone.ERROR
        SUCCESS_KEYWORDS.any { it in message } -> LogTone.SUCCESS
        else -> LogTone.NORMAL
    }

    fun logLines(logs: List<LogEntry>): List<LogLine> = logs.map { entry ->
        val (stamp, message) = splitLogLine(entry.line)
        LogLine(stamp, message, logTone(message))
    }

    private val ERROR_KEYWORDS = listOf(
        "失败", "错误", "无法", "未检测", "断开", "超时", "拒绝", "异常", "未授予", "请检查",
    )
    private val SUCCESS_KEYWORDS = listOf(
        "已连接", "连接成功", "已加入", "就绪", "已启动", "已发送", "已清空", "已停止",
    )
}
