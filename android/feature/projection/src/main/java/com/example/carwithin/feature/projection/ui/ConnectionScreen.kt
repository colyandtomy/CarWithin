package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.designsystem.component.SmallOutlineButton
import com.example.carwithin.core.designsystem.component.SmallPrimaryButton
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.component.StatusDot
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.session.link.HotspotState
import com.example.carwithin.feature.projection.HotspotScanItem
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun ConnectionScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val model = ui.model
    val colors = MaterialTheme.colorScheme
    var confirmHotspot by remember { mutableStateOf(false) }

    LaunchedEffect(model) {
        if (!state.connected && !state.connecting) actions.inspectConnections()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "连接设置",
            subtitle = "已保存连接、仪表热点与 P2P 设备",
            onBack = actions::back,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SectionCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            CardLabel("已保存连接")
                            Text(
                                ui.savedConnectionName ?: "尚未保存连接",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                ui.savedConnectionKind ?: "扫码或连接仪表热点后会自动保存",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        if (ui.savedConnectionName != null) {
                            StatusBadge(ui.connectionBadge, active = ui.connectionBadgeActive)
                        }
                    }
                    if (ui.savedConnectionName == null) {
                        Text(
                            "扫码连接，或在下方扫描并选择仪表热点，连接成功后会自动保存。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (state.connected || state.connecting) {
                        OutlineButton(
                            text = "断开仪表",
                            onClick = actions::disconnectInstrument,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (model.supportsAp) {
                GroupLabel("热点连接")
                SectionCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("扫描附近热点", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "仅显示名称匹配当前车型仪表的热点，选择后使用默认密码（${model.apPassword}）连接。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton(
                                text = if (ui.hotspotScanning) "扫描中…" else "扫描热点",
                                onClick = actions::scanHotspots,
                                modifier = Modifier.weight(1f),
                                enabled = !ui.hotspotScanning && ui.hotspotConnectingSsid == null,
                            )
                            OutlineButton(
                                text = "检查已连接热点",
                                onClick = actions::checkExistingConnections,
                                modifier = Modifier.weight(1f),
                                enabled = ui.hotspotConnectingSsid == null,
                            )
                        }
                        if (ui.hotspotScanning) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProgressRing(size = 18.dp, strokeWidth = 2.dp)
                                Text(
                                    "正在扫描附近热点…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        ui.hotspotConnectingSsid?.let { ssid ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProgressRing(size = 18.dp, strokeWidth = 2.dp)
                                Text(
                                    "正在连接 $ssid…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        ui.hotspotError?.let { error ->
                            Text(error, style = MaterialTheme.typography.bodySmall, color = Error)
                        }
                        if (ui.session.hotspotState is HotspotState.Scanned) {
                            if (ui.hotspotNetworks.isEmpty() && !ui.hotspotScanning) {
                                Text(
                                    "未发现可能的仪表热点，请确认车机热点已开启后重新扫描。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            } else if (ui.hotspotNetworks.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ui.hotspotNetworks.forEach { item ->
                                        HotspotRow(
                                            item = item,
                                            connecting = ui.hotspotConnectingSsid == item.network.ssid,
                                            enabled = ui.hotspotConnectingSsid == null && !ui.hotspotScanning,
                                            onConnect = { actions.connectHotspotNetwork(item.network) },
                                        )
                                    }
                                }
                            }
                        }
                        if (ui.wifiPermissionDenied) {
                            Text(
                                "未授予附近设备与精准定位权限时无法扫描和连接热点。",
                                style = MaterialTheme.typography.bodySmall,
                                color = Error,
                            )
                            SmallOutlineButton(
                                text = "打开应用权限设置",
                                onClick = actions::openAppDetails,
                            )
                        }
                    }
                }
            }

            val detectedHotspot = state.hotspot
            if (detectedHotspot != null && !state.connected) {
                val ap = detectedHotspot
                SectionCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardLabel("已检测到的仪表热点")
                        Text(ap.label, style = MaterialTheme.typography.bodyLarge)
                        if (model.usesNamedAp && ap.ssid == null && !ui.environment.fineLocationGranted) {
                            Text(
                                "需要精确位置权限和系统定位开关才能读取热点名称。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            OutlineButton(
                                text = "允许读取热点名称",
                                onClick = actions::requestHotspotLocationPermission,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            Text(
                                "确认是仪表热点后再连接，连接后可能立即开始投屏。",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            PrimaryButton(
                                text = "使用当前仪表热点",
                                onClick = { confirmHotspot = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (model.supportsPeer) {
                GroupLabel("P2P 仪表")
                SectionCard {
                    Column {
                        SettingRow(
                            ImageVector.vectorResource(DesignR.drawable.ic_link),
                            "检查已有连接",
                            description = "同时检查已有的 P2P 组和仪表热点",
                            onClick = actions::checkExistingConnections,
                        )
                        state.existingPeer?.let { peer ->
                            CardDivider()
                            if (model.matchesP2p(peer.name(), state.showAllP2pDevices)) {
                                SettingRow(
                                    ImageVector.vectorResource(DesignR.drawable.ic_link),
                                    "使用已连接的 P2P 设备",
                                    description = "${peer.name()} · ${peer.mac()}",
                                    onClick = { actions.reusePeer(peer) },
                                )
                            } else {
                                Text(
                                    "检测到已有 P2P 连接，名称未匹配此档位。请核对设备，必要时开启「显示全部 P2P 设备」。",
                                    Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        CardDivider()
                        SettingRow(
                            ImageVector.vectorResource(DesignR.drawable.ic_wifi),
                            "扫描 P2P 仪表",
                            description = model.connectionMethod,
                            onClick = actions::scanPeers,
                        )
                        CardDivider()
                        SettingRow(
                            ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                            "显示全部 P2P 设备",
                            trailing = {
                                Switch(state.showAllP2pDevices, onCheckedChange = actions::setShowAllP2pDevices)
                            },
                            showChevron = false,
                        )
                        if (state.showAllP2pDevices) {
                            Text(
                                "请核对设备名称和 MAC 地址，再选择与当前输出对应的仪表。",
                                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        if (ui.wifiPermissionDenied) {
                            Column(Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                                Text(
                                    "请在系统设置中允许附近 Wi-Fi 设备或精确位置，然后重新扫描。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Error,
                                )
                                AppTextButton("打开应用权限设置", onClick = actions::openAppDetails)
                            }
                        }
                        val matched = state.peers
                            .filter { model.matchesP2p(it.name, state.showAllP2pDevices) }
                            .sortedBy { it.name }
                        matched.forEach { device ->
                            CardDivider()
                            SettingRow(
                                ImageVector.vectorResource(DesignR.drawable.ic_console),
                                device.name,
                                description = device.address,
                                onClick = { actions.connectPeer(device) },
                            )
                        }
                        if (state.peers.isNotEmpty() && matched.isEmpty()) {
                            Text(
                                "没有匹配的设备。可开启「显示全部 P2P 设备」核对名称和地址。",
                                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            GroupLabel("系统")
            SectionCard {
                SettingRow(
                    ImageVector.vectorResource(DesignR.drawable.ic_wifi),
                    "系统 Wi-Fi",
                    description = "在系统设置中查看或切换当前 Wi-Fi",
                    external = true,
                    onClick = actions::openWifiSettings,
                )
                CardDivider()
                SettingRow(
                    ImageVector.vectorResource(DesignR.drawable.ic_qr),
                    "扫码连接",
                    description = "扫描仪表盘上的 Wi-Fi 二维码",
                    onClick = actions::openScan,
                )
            }
        }
    }

    LaunchedEffect(state.hotspot) {
        if (state.hotspot == null) confirmHotspot = false
    }
    if (confirmHotspot) {
        state.hotspot?.let { ap ->
            AlertDialog(
                onDismissRequest = { confirmHotspot = false },
                title = { Text("确认这是仪表热点？") },
                text = {
                    Text(ap.label + "\n请在系统中核对名称和网关。连接后可能立即投屏，切勿选择家庭或办公网络。")
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmHotspot = false
                        actions.connectHotspot(ap)
                    }) { Text("确认连接") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmHotspot = false }) { Text("取消") }
                },
            )
        }
    }
}

@Composable
private fun HotspotRow(
    item: HotspotScanItem,
    connecting: Boolean,
    enabled: Boolean,
    onConnect: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .background(SurfaceVariant).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(
            color = if (item.isInstrument) Primary else Outline,
            size = 8.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.network.ssid, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                (if (item.isInstrument) "仪表热点 · " else "其他网络 · ") + item.signalText,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        if (connecting) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ProgressRing(size = 16.dp, strokeWidth = 2.dp)
                Text("连接中", style = MaterialTheme.typography.labelMedium, color = Primary)
            }
        } else {
            SmallPrimaryButton(
                text = "连接",
                onClick = onConnect,
                enabled = enabled,
            )
        }
    }
}
