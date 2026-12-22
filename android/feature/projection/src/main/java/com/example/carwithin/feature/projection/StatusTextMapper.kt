package com.example.carwithin.feature.projection

import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.CanvasSize
import com.example.carwithin.core.model.profile.CarLifeResolutionMode
import com.example.carwithin.core.session.engine.ProjectionState

/** All derived Chinese display strings, kept pure so they can be unit-tested verbatim. */
object StatusTextMapper {
    fun homeStatus(
        state: ProjectionState,
        selectedHost: HostSpec?,
        environment: ProjectionEnvironment,
    ): String = when {
        state.carLifeRunning -> state.sourceText
        selectedHost != null -> selectedHost.title
        environment.installedHosts.any { it.id == com.example.carwithin.core.model.host.CarLifeHostId.HONOR } ->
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

    fun vehicleDisplayName(state: ProjectionState, model: InstrumentSpec): String =
        state.vehicleLabel.ifBlank { model.title }
}
