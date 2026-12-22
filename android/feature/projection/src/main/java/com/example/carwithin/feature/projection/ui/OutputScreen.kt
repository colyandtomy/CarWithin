package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.Rule
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentBlue
import com.example.carwithin.core.designsystem.theme.AccentGray
import com.example.carwithin.core.designsystem.theme.AccentGreen
import com.example.carwithin.core.designsystem.theme.AccentIndigo
import com.example.carwithin.core.designsystem.theme.AccentOrange
import com.example.carwithin.core.designsystem.theme.AccentRed
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun OutputScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val model = ui.model
    var editingArea by remember(model) { mutableStateOf(false) }
    LaunchedEffect(model, ui.resumed, state.connected, state.connecting) {
        if (ui.resumed && !state.connected && !state.connecting) actions.inspectConnections()
    }
    Group("输出设置") {
        Setting(Icons.Outlined.Share, AccentIndigo, "当前输出", model.title, enabled = false)
        Rule()
        Setting(Icons.Outlined.Settings, AccentGray, "显示区域", enabled = !state.outputRunning) {
            editingArea = true
        }
        Rule()
        Setting(
            if (state.connected) Icons.Outlined.CheckCircle else Icons.Outlined.Share,
            if (state.connected) AccentGreen else AccentGray,
            state.connectionText,
        )
        Rule()
        if (!state.connected) {
            Text(
                model.connectionMethod + "\n" + model.setup,
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (!state.connected && !state.connecting && model.supportsPeer) {
            Rule()
            Setting(
                Icons.Outlined.Refresh,
                AccentBlue,
                "检查已有连接",
                subtitle = "同时检查已有的 P2P 组和仪表热点",
            ) { actions.checkExistingConnections() }
            state.existingPeer?.let { peer ->
                if (model.matchesP2p(peer.name(), state.showAllP2pDevices)) {
                    Setting(
                        Icons.Outlined.CheckCircle,
                        AccentGreen,
                        "使用已连接的 P2P 设备",
                        subtitle = peer.name() + " · " + peer.mac(),
                    ) { actions.reusePeer(peer) }
                } else {
                    Text(
                        "检测到已有 P2P 连接，名称未匹配此档位。请核对设备，必要时显示全部设备。",
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Rule()
            Setting(Icons.Outlined.Search, AccentBlue, "扫描 P2P 仪表", onClick = { actions.scanPeers() })
            Rule()
            Setting(Icons.Outlined.Settings, AccentGray, "显示全部 P2P 设备", trailing = {
                Switch(state.showAllP2pDevices, onCheckedChange = { actions.setShowAllP2pDevices(it) })
            })
            if (state.showAllP2pDevices) {
                Text(
                    "请核对设备名称和 MAC 地址，再选择与当前输出对应的仪表。",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.peers.isNotEmpty() &&
                state.peers.none { model.matchesP2p(it.name, state.showAllP2pDevices) }
            ) {
                Text(
                    "没有匹配的设备。可开启「显示全部 P2P 设备」核对名称和地址。",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (ui.wifiPermissionDenied) {
                Text(
                    "请在应用权限中允许附近 Wi-Fi 设备或精确位置，然后重新扫描。",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(
                    onClick = { actions.openAppDetails() },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("打开应用权限设置") }
            }
            state.peers.filter { model.matchesP2p(it.name, state.showAllP2pDevices) }
                .sortedBy { it.name }.forEach { device ->
                    Rule()
                    Setting(
                        ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                        AccentIndigo,
                        device.name,
                        device.address,
                    ) { actions.connectPeer(device) }
                }
            if (model.supportsAp) {
                Rule()
                HotspotChoice(ui, actions)
            }
        }
        if (state.connected || state.connecting) {
            Rule()
            Setting(Icons.Outlined.Close, AccentRed, "断开仪表", onClick = { actions.disconnectInstrument() })
        }
    }
    Group("连接测试与投屏") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            InstrumentStatus(ui)
            state.outputFailure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(ui.outputGuide, style = MaterialTheme.typography.bodyMedium)
        }
        Rule()
        if (state.testPattern) {
            Setting(
                ImageVector.vectorResource(DesignR.drawable.ic_stop_screen),
                AccentRed,
                "停止测试",
            ) { actions.stopTestPattern() }
        } else if (state.outputRunning) {
            Setting(
                ImageVector.vectorResource(DesignR.drawable.ic_stop_screen),
                AccentRed,
                "停止仪表投屏",
            ) { actions.pauseOutput() }
        } else if (state.carLifeRunning) {
            Setting(
                Icons.Outlined.PlayArrow,
                AccentBlue,
                "投送 CarLife",
                enabled = state.connected,
            ) { actions.resumeOutput() }
        } else {
            Setting(
                ImageVector.vectorResource(DesignR.drawable.ic_test_grid),
                AccentOrange,
                "动态测试图",
                enabled = state.connected,
            ) { actions.startTestPattern() }
        }
    }
    if (editingArea) {
        OutputDisplayAreaDialog(
            model,
            state.displayArea,
            dismiss = { editingArea = false },
        ) { area ->
            actions.saveDisplayArea(area)
            editingArea = false
        }
    }
}

@Composable
private fun HotspotChoice(ui: ProjectionUiState, actions: ProjectionActions) {
    val model = ui.model
    val ap = ui.session.hotspot
    var confirming by remember(model, ap) { mutableStateOf(false) }
    Text("仪表热点（AP）", Modifier.padding(start = 16.dp, top = 12.dp), fontWeight = FontWeight.SemiBold)
    Text(
        ap?.label ?: "未发现可用热点。如车机提供热点，请在系统加入仪表 Wi-Fi 后返回检查。",
        Modifier.padding(16.dp),
        style = MaterialTheme.typography.bodySmall,
    )
    if (ap != null) {
        if (model.usesNamedAp && ap.ssid == null && !ui.environment.fineLocationGranted) {
            Setting(
                Icons.Outlined.Settings,
                AccentBlue,
                "允许读取热点名称",
                subtitle = "需要精确位置权限和系统定位开关",
            ) { actions.requestHotspotLocationPermission() }
        } else {
            Setting(Icons.Outlined.Share, AccentIndigo, "使用当前仪表热点") {
                confirming = true
            }
        }
        if (confirming) AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("确认这是仪表热点？") },
            text = { Text(ap.label + "\n请在系统中核对名称和网关。连接后可能立即投屏，切勿选择家庭或办公网络。") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    actions.connectHotspot(ap)
                }) { Text("确认连接") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("取消") } },
        )
    }
}
